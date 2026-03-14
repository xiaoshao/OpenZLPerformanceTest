#!/bin/bash
# OpenZL Compression Benchmark Runner
# Usage: ./run_benchmark.sh [pattern] [--detailed]

set -e

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

DETAILED=false
PATTERN="lineitem_*"

# Parse arguments
for arg in "$@"; do
    case $arg in
        --detailed)
            DETAILED=true
            shift
            ;;
        *)
            PATTERN="$arg"
            ;;
    esac
done

echo -e "${BLUE}========================================${NC}"
echo -e "${BLUE}  OpenZL Compression Benchmark${NC}"
echo -e "${BLUE}========================================${NC}"
echo ""

# Check Java
if ! command -v java &> /dev/null; then
    echo -e "${RED}Error: Java is not installed${NC}"
    exit 1
fi

JAVA_VERSION=$(java -version 2>&1 | head -n 1 | cut -d'"' -f2)
echo -e "✓ Java version: ${GREEN}$JAVA_VERSION${NC}"

# Check Maven
if ! command -v mvn &> /dev/null; then
    echo -e "${RED}Error: Maven is not installed${NC}"
    exit 1
fi

echo -e "✓ Maven is available"
echo -e "✓ File pattern: ${GREEN}$PATTERN${NC}"
echo -e "✓ Report type: ${GREEN}$($DETAILED && echo 'Detailed (with CPU/Memory/IO)' || echo 'Standard')${NC}"

# Check if JAR exists
JAR_FILE="target/openzl-compressor-1.0.0.jar"
if [ ! -f "$JAR_FILE" ]; then
    echo -e "${YELLOW}Building project...${NC}"
    mvn clean package -DskipTests -q
    echo -e "✓ Build completed"
else
    echo -e "✓ Using existing JAR: $JAR_FILE"
fi

# Create output directories
mkdir -p output/openzl output/zstd reports

# Run benchmark
echo ""
echo -e "${BLUE}----------------------------------------${NC}"
echo -e "${BLUE}Running Benchmark...${NC}"
echo -e "${BLUE}----------------------------------------${NC}"
echo ""

LOG_FILE="reports/benchmark_$(date +%Y%m%d_%H%M%S).log"

echo "Command: java -jar $JAR_FILE --benchmark --pattern='$PATTERN'"
echo "Log file: $LOG_FILE"
echo ""

# Run benchmark and capture output
java -jar "$JAR_FILE" --benchmark --pattern="$PATTERN" 2>&1 | tee "$LOG_FILE"

BENCHMARK_STATUS=${PIPESTATUS[0]}

if [ $BENCHMARK_STATUS -ne 0 ]; then
    echo -e "${RED}Benchmark failed with exit code $BENCHMARK_STATUS${NC}"
    exit 1
fi

echo ""
echo -e "${GREEN}✓ Benchmark completed successfully${NC}"

# Check if Python is available for PDF generation
if command -v python3 &> /dev/null; then
    echo ""
    echo -e "${BLUE}----------------------------------------${NC}"
    echo -e "${BLUE}Generating PDF Report...${NC}"
    echo -e "${BLUE}----------------------------------------${NC}"
    echo ""
    
    # Check if venv exists
    if [ -d "venv" ]; then
        source venv/bin/activate
    fi
    
    # Generate appropriate report
    if [ "$DETAILED" = true ]; then
        echo "Generating detailed report with CPU/Memory/IO metrics..."
        if python3 generate_detailed_report.py --output-dir reports; then
            echo -e "${GREEN}✓ Detailed PDF report generated successfully${NC}"
            REPORT_PATTERN="detailed_compression_report_*.pdf"
        else
            echo -e "${YELLOW}⚠ Detailed report generation failed, trying standard report...${NC}"
            python3 generate_report.py "$LOG_FILE"
            REPORT_PATTERN="compression_report_*.pdf"
        fi
    else
        echo "Generating standard report..."
        if python3 generate_report.py "$LOG_FILE"; then
            echo -e "${GREEN}✓ PDF report generated successfully${NC}"
            REPORT_PATTERN="compression_report_*.pdf"
        else
            echo -e "${YELLOW}⚠ PDF generation failed${NC}"
        fi
    fi
    
    # Find the latest report
    LATEST_REPORT=$(ls -t reports/$REPORT_PATTERN 2>/dev/null | head -1)
    if [ -n "$LATEST_REPORT" ]; then
        echo -e "📄 Report: ${GREEN}$LATEST_REPORT${NC}"
        
        # Open report (macOS)
        if [[ "$OSTYPE" == "darwin"* ]]; then
            echo ""
            read -p "Open report? (y/n) " -n 1 -r
            echo
            if [[ $REPLY =~ ^[Yy]$ ]]; then
                open "$LATEST_REPORT"
            fi
        fi
    fi
else
    echo -e "${YELLOW}⚠ Python not available, skipping PDF generation${NC}"
fi

# Summary
echo ""
echo -e "${BLUE}========================================${NC}"
echo -e "${GREEN}Benchmark Complete!${NC}"
echo -e "${BLUE}========================================${NC}"
echo ""
echo "Output locations:"
echo "  - OpenZL: $(pwd)/output/openzl/"
echo "  - Zstd:   $(pwd)/output/zstd/"
echo "  - Reports: $(pwd)/reports/"
echo "  - Log:    $LOG_FILE"
echo ""

# Show compressed files
echo "Compressed files:"
ls -lh output/openzl/ 2>/dev/null | tail -n +2 | awk '{printf "  [OpenZL] %-30s %8s\n", $9, $5}'
ls -lh output/zstd/ 2>/dev/null | tail -n +2 | awk '{printf "  [Zstd]   %-30s %8s\n", $9, $5}'

echo ""
echo "Quick commands:"
echo "  ./run_benchmark.sh --detailed    # Generate detailed report with all metrics"
echo "  python3 generate_detailed_report.py  # Generate detailed report from existing data"
echo ""
