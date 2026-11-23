#!/usr/bin/env bash
# ==============================================================================
# Ranking validation: SDSim vs. real HAProxy on heterogeneous backends.
#
# Pins backends, HAProxy, and the load generator to separate physical cores,
# runs every policy for REPS replications per offered rate (policy order shuffled
# per replication), then compares the measured ranking with SDSim's.
#
# Requirements: compiled classes in bin/ (see COMMANDS.md), podman (or docker),
# taskset. HAProxy runs from the official image docker.io/library/haproxy:3.0-alpine.
#
# Tunables (environment variables): WORKERS RATES REPS REQUESTS WARMUP
#   BACKEND_CPUS PROXY_CPU LOADGEN_CPUS OUT
# The defaults assume 6 cores with adjacent SMT siblings (CPU 0/1 = core 0, ...):
# backends on one thread of cores 0-3, HAProxy on core 4, the load generator on core 5.
# ==============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CP="$ROOT/bin:$ROOT/lib/*:$ROOT/lib/jmh/*"   # commons-math3 is in lib/jmh
WORKERS="${WORKERS:-1,1,2}"
RATES="${RATES:-600 750}"
REPS="${REPS:-10}"
REQUESTS="${REQUESTS:-3000}"
WARMUP="${WARMUP:-500}"
BACKEND_CPUS="${BACKEND_CPUS:-0,2,4,6}"
PROXY_CPU="${PROXY_CPU:-8}"
LOADGEN_CPUS="${LOADGEN_CPUS:-10,11}"
OUT="${OUT:-$ROOT/validation/results/ranking-$(date +%Y%m%d-%H%M%S)}"
ENGINE="$(command -v podman || command -v docker)"
IMAGE="docker.io/library/haproxy:3.0-alpine"
BASE_PORT=18181
PROXY_PORT=18180
CONTAINER="sdsim-ranking-haproxy"

mkdir -p "$OUT"
IFS=',' read -r -a WORKER_ARR <<< "$WORKERS"
BACKEND_JVM_CPUS="$(awk -F, '{print NF}' <<< "$BACKEND_CPUS")"

cleanup() {
    "$ENGINE" rm -f "$CONTAINER" >/dev/null 2>&1 || true
    [[ -n "${BACKENDS_PID:-}" ]] && kill "$BACKENDS_PID" 2>/dev/null || true
}
trap cleanup EXIT

wait_for_port() {
    for _ in $(seq 1 100); do
        (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null && return 0
        sleep 0.1
    done
    echo "Port $1 did not open" >&2
    return 1
}

start_haproxy() {
    local balance="$1" cfg="$OUT/haproxy-$2.cfg"
    {
        echo "global"
        echo "    maxconn 20000"
        echo "    nbthread 1"
        echo "defaults"
        echo "    mode http"
        echo "    maxconn 20000"
        echo "    timeout connect 5s"
        echo "    timeout client 60s"
        echo "    timeout server 60s"
        echo "frontend fe"
        echo "    bind 127.0.0.1:$PROXY_PORT"
        echo "    default_backend be"
        echo "backend be"
        echo "    balance $balance"
        for i in "${!WORKER_ARR[@]}"; do
            echo "    server b$((i + 1)) 127.0.0.1:$((BASE_PORT + i))"
        done
    } > "$cfg"
    # Rootless podman cannot delegate the cpuset controller. Run HAProxy as container-root (mapped to
    # this user) so its threads can be pinned with taskset after start.
    "$ENGINE" run -d --rm --name "$CONTAINER" --network host --user 0 \
        -v "$cfg:/usr/local/etc/haproxy/haproxy.cfg:ro,Z" "$IMAGE" >/dev/null
    wait_for_port "$PROXY_PORT"
    local pids
    pids="$("$ENGINE" top "$CONTAINER" hpid | tail -n +2)"
    for pid in $pids; do taskset -acp "$PROXY_CPU" "$pid" >/dev/null; done
    if [[ -z "${AFFINITY_CHECKED:-}" ]]; then
        for pid in $pids; do
            echo "haproxy_affinity_pid_${pid}=$(taskset -cp "$pid" | sed 's/.*: //')" >> "$OUT/environment.txt"
        done
        AFFINITY_CHECKED=1
    fi
}

stop_haproxy() {
    "$ENGINE" rm -f "$CONTAINER" >/dev/null 2>&1 || true
}

declare -A BALANCE=([roundrobin]="roundrobin" [leastconn]="leastconn" [p2c]="random(2)")

echo "[INFO] Results directory: $OUT"
echo "[INFO] Starting backends ($WORKERS workers) pinned to CPUs $BACKEND_CPUS"
taskset -c "$BACKEND_CPUS" java -XX:+UseSerialGC -Xms512m -Xmx512m -XX:ActiveProcessorCount="$BACKEND_JVM_CPUS" \
    -cp "$CP" submission.examples.HeterogeneousRankingValidation backends "$WORKERS" "$BASE_PORT" \
    > "$OUT/backends.log" 2>&1 &
BACKENDS_PID=$!
for _ in $(seq 1 300); do grep -q READY "$OUT/backends.log" && break; sleep 0.1; done
grep -q READY "$OUT/backends.log" || { echo "Backends failed to start" >&2; cat "$OUT/backends.log" >&2; exit 1; }

{
    echo "date=$(date -Iseconds)"
    echo "host=$(uname -srm)"
    echo "cpu=$(lscpu | sed -n 's/^Model name:\s*//p')"
    echo "java=$(java -version 2>&1 | head -1)"
    echo "haproxy=$("$ENGINE" run --rm "$IMAGE" haproxy -v 2>/dev/null | head -1)"
    echo "workers=$WORKERS rates=$RATES reps=$REPS requests=$REQUESTS warmup=$WARMUP"
    echo "backend_cpus=$BACKEND_CPUS proxy_cpu=$PROXY_CPU loadgen_cpus=$LOADGEN_CPUS"
} > "$OUT/environment.txt"

for rate in $RATES; do
    for rep in $(seq 1 "$REPS"); do
        seed=$((rate * 1000 + rep))
        echo "$seed" > "$OUT/rate${rate}_rep${rep}.seed"
        # Shuffle policy order per replication so slow drift cannot favour one policy
        order="$(printf '%s\n' roundrobin leastconn p2c | shuf --random-source=<(yes "$seed"))"
        for pol in $order; do
            start_haproxy "${BALANCE[$pol]}" "$pol"
            taskset -c "$LOADGEN_CPUS" java -XX:ActiveProcessorCount=2 -cp "$CP" \
                submission.examples.HeterogeneousRankingValidation loadgen \
                "http://127.0.0.1:$PROXY_PORT" "$rate" "$REQUESTS" "$seed" "$OUT/rate${rate}_rep${rep}_${pol}.csv" \
                | sed "s/^/[rate $rate rep $rep $pol] /"
            stop_haproxy
            sleep 1
        done
    done
done

echo "[INFO] Analysing..."
java -cp "$CP" submission.examples.HeterogeneousRankingValidation analyze "$OUT" "$WORKERS" "$WARMUP" | tee "$OUT/analysis.txt"
