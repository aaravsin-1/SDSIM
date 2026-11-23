#!/usr/bin/env bash
# Builds SDSim_Project_Report.pdf from report.tex (run twice for TOC / references).
set -euo pipefail
cd "$(dirname "$0")"
for i in 1 2; do
  pdflatex -interaction=nonstopmode -halt-on-error -jobname=SDSim_Project_Report report.tex > build.log
done
rm -f SDSim_Project_Report.{aux,toc,lof,lot,lol,out}
echo "Built $(pwd)/SDSim_Project_Report.pdf"
