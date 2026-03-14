#!/usr/bin/env python3
"""
Generate detailed PDF report from compression benchmark results
Includes: Original, OpenZL, Zstd sizes + CPU/Memory/IO/Duration metrics
"""

import re
import sys
import os
from datetime import datetime
from pathlib import Path

# Try to import reportlab
try:
    from reportlab.lib import colors
    from reportlab.lib.pagesizes import letter, A4, landscape
    from reportlab.lib.styles import getSampleStyleSheet, ParagraphStyle
    from reportlab.lib.units import inch, cm
    from reportlab.platypus import SimpleDocTemplate, Table, TableStyle, Paragraph, Spacer, Image, PageBreak
    from reportlab.lib.enums import TA_CENTER, TA_LEFT, TA_RIGHT
    REPORTLAB_AVAILABLE = True
except ImportError:
    REPORTLAB_AVAILABLE = False
    print("Error: reportlab not installed. Install with: pip install reportlab")
    sys.exit(1)

try:
    import matplotlib.pyplot as plt
    import matplotlib
    import numpy as np
    matplotlib.use('Agg')
    MATPLOTLIB_AVAILABLE = True
except ImportError:
    MATPLOTLIB_AVAILABLE = False


class DetailedReportGenerator:
    def __init__(self, output_dir="reports"):
        self.output_dir = Path(output_dir)
        self.output_dir.mkdir(exist_ok=True)
        self.results = []
        self.summary = {}
        
    def parse_benchmark_output(self, log_content):
        """Parse detailed benchmark output with all metrics"""
        # Pattern to match file sections
        # Format: 📄 lineitem_XXX.ext (TYPE) - XX.XX MB
        
        lines = log_content.split('\n')
        current_file = None
        
        for line in lines:
            # File header
            file_match = re.match(r'📄\s+(\S+)\s+\((\w+)\)\s+-\s+([\d.]+)\s+MB', line)
            if file_match:
                filename = file_match.group(1)
                filetype = file_match.group(2)
                size_mb = float(file_match.group(3))
                
                current_file = {
                    'filename': filename,
                    'type': filetype,
                    'original_mb': size_mb,
                    'openzl': {},
                    'zstd': {}
                }
                self.results.append(current_file)
                continue
            
            if current_file:
                # Parse OpenZL row
                if 'OpenZL' in line and 'x' in line and 'MB' in line:
                    # Extract metrics from log line
                    parts = line.split('|')
                    if len(parts) >= 7:
                        try:
                            current_file['openzl'] = {
                                'size_mb': self._extract_mb(parts[2]),
                                'ratio': self._extract_ratio(parts[1]),
                                'duration_ms': self._extract_duration(parts[3]),
                                'speed_mbps': self._extract_number(parts[4]),
                                'cpu_time_s': self._extract_cpu(parts[5]),
                                'memory_mb': self._extract_memory(parts[6]),
                            }
                        except:
                            pass
                
                # Parse Zstd row
                elif 'Zstd' in line and 'x' in line and 'MB' in line:
                    parts = line.split('|')
                    if len(parts) >= 7:
                        try:
                            current_file['zstd'] = {
                                'size_mb': self._extract_mb(parts[2]),
                                'ratio': self._extract_ratio(parts[1]),
                                'duration_ms': self._extract_duration(parts[3]),
                                'speed_mbps': self._extract_number(parts[4]),
                                'cpu_time_s': self._extract_cpu(parts[5]),
                                'memory_mb': self._extract_memory(parts[6]),
                            }
                        except:
                            pass
        
        return len(self.results) > 0
    
    def _extract_mb(self, text):
        match = re.search(r'([\d.]+)\s*MB', text)
        return float(match.group(1)) if match else 0
    
    def _extract_ratio(self, text):
        match = re.search(r'([\d.]+)x', text)
        return float(match.group(1)) if match else 0
    
    def _extract_duration(self, text):
        match = re.search(r'([\d,]+)\s*ms', text)
        if match:
            return int(match.group(1).replace(',', ''))
        return 0
    
    def _extract_number(self, text):
        match = re.search(r'([\d.]+)', text)
        return float(match.group(1)) if match else 0
    
    def _extract_cpu(self, text):
        # Format: 7.3s/12%
        match = re.search(r'([\d.]+)s', text)
        return float(match.group(1)) if match else 0
    
    def _extract_memory(self, text):
        match = re.search(r'(\d+)MB', text)
        return int(match.group(1)) if match else 0
    
    def collect_from_files(self):
        """Collect basic data from compressed files"""
        input_dir = Path("input")
        openzl_dir = Path("output/openzl")
        zstd_dir = Path("output/zstd")
        
        if not input_dir.exists():
            return False
        
        self.results = []
        
        for input_file in sorted(input_dir.glob("lineitem_*")):
            if not input_file.is_file() or input_file.name == 'README.txt':
                continue
            
            filename = input_file.name
            size_mb = input_file.stat().st_size / (1024 * 1024)
            
            if filename.endswith('.csv'):
                filetype = 'CSV'
            elif filename.endswith('.parquet'):
                filetype = 'Parquet'
            elif filename.endswith('.avro'):
                filetype = 'Avro'
            else:
                continue
            
            result = {
                'filename': filename,
                'type': filetype,
                'original_mb': size_mb,
                'openzl': {'size_mb': 0, 'ratio': 0, 'duration_ms': 0, 'speed_mbps': 0, 'cpu_time_s': 0, 'memory_mb': 0},
                'zstd': {'size_mb': 0, 'ratio': 0, 'duration_ms': 0, 'speed_mbps': 0, 'cpu_time_s': 0, 'memory_mb': 0}
            }
            
            # Get compressed sizes
            openzl_file = openzl_dir / f"{filename}.ozl"
            if openzl_file.exists():
                ozl_size = openzl_file.stat().st_size / (1024 * 1024)
                result['openzl']['size_mb'] = ozl_size
                result['openzl']['ratio'] = size_mb / ozl_size if ozl_size > 0 else 0
            
            zstd_file = zstd_dir / f"{filename}.zst"
            if zstd_file.exists():
                zst_size = zstd_file.stat().st_size / (1024 * 1024)
                result['zstd']['size_mb'] = zst_size
                result['zstd']['ratio'] = size_mb / zst_size if zst_size > 0 else 0
            
            self.results.append(result)
        
        # Calculate summary
        if self.results:
            total_original = sum(r['original_mb'] for r in self.results)
            total_openzl = sum(r['openzl']['size_mb'] for r in self.results)
            total_zstd = sum(r['zstd']['size_mb'] for r in self.results)
            
            self.summary = {
                'total_original': total_original,
                'openzl_size': total_openzl,
                'zstd_size': total_zstd,
                'openzl_ratio': total_original / total_openzl if total_openzl > 0 else 0,
                'zstd_ratio': total_original / total_zstd if total_zstd > 0 else 0,
                'winner': 'OpenZL' if total_openzl < total_zstd else 'Zstd',
                'file_count': len(self.results)
            }
        
        return len(self.results) > 0
    
    def generate_charts(self):
        """Generate charts showing Original vs OpenZL vs Zstd sizes"""
        if not MATPLOTLIB_AVAILABLE or not self.results:
            return None
        
        charts_dir = self.output_dir / "charts"
        charts_dir.mkdir(exist_ok=True)
        
        chart_files = []
        
        # Chart 1: Three-bar comparison (Original, OpenZL, Zstd)
        fig, ax = plt.subplots(figsize=(14, 7))
        
        files = [r['filename'].replace('lineitem_', '').replace('.csv', '').replace('.parquet', '').replace('.avro', '') 
                 for r in self.results]
        original_sizes = [r['original_mb'] for r in self.results]
        openzl_sizes = [r['openzl']['size_mb'] for r in self.results]
        zstd_sizes = [r['zstd']['size_mb'] for r in self.results]
        
        x = np.arange(len(files))
        width = 0.25
        
        bars1 = ax.bar(x - width, original_sizes, width, label='Original', color='#E74C3C', alpha=0.85)
        bars2 = ax.bar(x, openzl_sizes, width, label='OpenZL', color='#3498DB', alpha=0.85)
        bars3 = ax.bar(x + width, zstd_sizes, width, label='Zstd', color='#27AE60', alpha=0.85)
        
        ax.set_xlabel('Test File', fontsize=12, fontweight='bold')
        ax.set_ylabel('Size (MB)', fontsize=12, fontweight='bold')
        ax.set_title('File Size Comparison: Original vs OpenZL vs Zstd', fontsize=14, fontweight='bold', pad=15)
        ax.set_xticks(x)
        ax.set_xticklabels(files, rotation=45, ha='right', fontsize=9)
        ax.legend(loc='upper right', fontsize=11, framealpha=0.9)
        ax.grid(axis='y', alpha=0.3, linestyle='--', linewidth=0.5)
        
        # Add value labels
        def add_labels(bars):
            for bar in bars:
                height = bar.get_height()
                if height > 10:
                    ax.text(bar.get_x() + bar.get_width()/2., height,
                           f'{height:.0f}',
                           ha='center', va='bottom', fontsize=7, rotation=90)
        
        add_labels(bars1)
        add_labels(bars2)
        add_labels(bars3)
        
        plt.tight_layout()
        chart1 = charts_dir / "detailed_size_comparison.png"
        plt.savefig(chart1, dpi=150, bbox_inches='tight')
        plt.close()
        chart_files.append(chart1)
        
        # Chart 2: Compression ratio comparison
        fig, ax = plt.subplots(figsize=(12, 6))
        
        openzl_ratios = [r['openzl']['ratio'] for r in self.results]
        zstd_ratios = [r['zstd']['ratio'] for r in self.results]
        
        x = np.arange(len(files))
        width = 0.35
        
        bars1 = ax.bar(x - width/2, openzl_ratios, width, label='OpenZL', color='#3498DB', alpha=0.85)
        bars2 = ax.bar(x + width/2, zstd_ratios, width, label='Zstd', color='#27AE60', alpha=0.85)
        
        ax.set_xlabel('Test File', fontsize=12, fontweight='bold')
        ax.set_ylabel('Compression Ratio', fontsize=12, fontweight='bold')
        ax.set_title('Compression Ratio Comparison (Higher is Better)', fontsize=14, fontweight='bold', pad=15)
        ax.set_xticks(x)
        ax.set_xticklabels(files, rotation=45, ha='right', fontsize=9)
        ax.legend(loc='upper right', fontsize=11)
        ax.grid(axis='y', alpha=0.3, linestyle='--')
        ax.axhline(y=1, color='red', linestyle='--', alpha=0.4, linewidth=1)
        
        for bars in [bars1, bars2]:
            for bar in bars:
                height = bar.get_height()
                if height > 0.5:
                    ax.text(bar.get_x() + bar.get_width()/2., height,
                           f'{height:.2f}x', ha='center', va='bottom', fontsize=8)
        
        plt.tight_layout()
        chart2 = charts_dir / "compression_ratio_detailed.png"
        plt.savefig(chart2, dpi=150, bbox_inches='tight')
        plt.close()
        chart_files.append(chart2)
        
        # Chart 3: By file type - stacked/grouped
        fig, ax = plt.subplots(figsize=(10, 6))
        
        types = ['CSV', 'Parquet', 'Avro']
        type_data = {t: {'original': 0, 'openzl': 0, 'zstd': 0} for t in types}
        
        for r in self.results:
            t = r['type']
            if t in type_data:
                type_data[t]['original'] += r['original_mb']
                type_data[t]['openzl'] += r['openzl']['size_mb']
                type_data[t]['zstd'] += r['zstd']['size_mb']
        
        x = np.arange(len(types))
        width = 0.25
        
        originals = [type_data[t]['original'] for t in types]
        openzls = [type_data[t]['openzl'] for t in types]
        zstds = [type_data[t]['zstd'] for t in types]
        
        bars1 = ax.bar(x - width, originals, width, label='Original', color='#E74C3C', alpha=0.85)
        bars2 = ax.bar(x, openzls, width, label='OpenZL', color='#3498DB', alpha=0.85)
        bars3 = ax.bar(x + width, zstds, width, label='Zstd', color='#27AE60', alpha=0.85)
        
        ax.set_xlabel('File Type', fontsize=12, fontweight='bold')
        ax.set_ylabel('Total Size (MB)', fontsize=12, fontweight='bold')
        ax.set_title('Total Size by File Type', fontsize=14, fontweight='bold', pad=15)
        ax.set_xticks(x)
        ax.set_xticklabels(types, fontsize=11)
        ax.legend(loc='upper right', fontsize=11)
        ax.grid(axis='y', alpha=0.3, linestyle='--')
        
        plt.tight_layout()
        chart3 = charts_dir / "size_by_type_detailed.png"
        plt.savefig(chart3, dpi=150, bbox_inches='tight')
        plt.close()
        chart_files.append(chart3)
        
        return chart_files
    
    def generate_pdf(self, with_charts=True):
        """Generate comprehensive PDF report"""
        timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
        output_file = self.output_dir / f"detailed_compression_report_{timestamp}.pdf"
        
        # Use landscape for better table display
        doc = SimpleDocTemplate(
            str(output_file),
            pagesize=landscape(A4),
            rightMargin=40,
            leftMargin=40,
            topMargin=40,
            bottomMargin=30
        )
        
        elements = []
        styles = getSampleStyleSheet()
        
        title_style = ParagraphStyle(
            'CustomTitle', parent=styles['Heading1'], fontSize=22,
            textColor=colors.HexColor('#2C3E50'), alignment=TA_CENTER, spaceAfter=15
        )
        heading_style = ParagraphStyle(
            'CustomHeading', parent=styles['Heading2'], fontSize=14,
            textColor=colors.HexColor('#2980B9'), spaceAfter=10, spaceBefore=15
        )
        
        # Cover
        elements.append(Spacer(1, 1*inch))
        elements.append(Paragraph("Compression Benchmark Report", title_style))
        elements.append(Paragraph("OpenZL vs Zstd - Detailed Analysis", styles['Heading2']))
        
        winner = self.summary.get('winner', 'Tie')
        winner_color = '#27AE60' if winner == 'OpenZL' else '#E74C3C'
        elements.append(Paragraph(
            f"<font color='{winner_color}' size='16'>🏆 Winner: {winner}</font>",
            ParagraphStyle('Winner', parent=styles['Normal'], alignment=TA_CENTER, spaceAfter=15)
        ))
        elements.append(Paragraph(f"Generated: {datetime.now().strftime('%Y-%m-%d %H:%M:%S')}", styles['Normal']))
        elements.append(PageBreak())
        
        # Summary Table
        elements.append(Paragraph("Executive Summary", heading_style))
        
        summary_data = [
            ['Metric', 'Original', 'OpenZL', 'Zstd', 'Advantage'],
            ['Total Size (MB)', 
             f"{self.summary.get('total_original', 0):.1f}",
             f"{self.summary.get('openzl_size', 0):.1f}",
             f"{self.summary.get('zstd_size', 0):.1f}",
             winner],
            ['Compression Ratio', '-',
             f"{self.summary.get('openzl_ratio', 0):.2f}x",
             f"{self.summary.get('zstd_ratio', 0):.2f}x",
             f"{abs(self.summary.get('openzl_ratio', 0) - self.summary.get('zstd_ratio', 0)):.2f}x"],
            ['Space Saved', '-',
             f"{(1 - self.summary.get('openzl_size', 0)/self.summary.get('total_original', 1))*100:.1f}%",
             f"{(1 - self.summary.get('zstd_size', 0)/self.summary.get('total_original', 1))*100:.1f}%",
             '-'],
        ]
        
        summary_table = Table(summary_data, colWidths=[2*inch, 1.5*inch, 1.5*inch, 1.5*inch, 1.5*inch])
        summary_table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#2980B9')),
            ('TEXTCOLOR', (0, 0), (-1, 0), colors.whitesmoke),
            ('ALIGN', (0, 0), (-1, -1), 'CENTER'),
            ('FONTNAME', (0, 0), (-1, 0), 'Helvetica-Bold'),
            ('FONTSIZE', (0, 0), (-1, 0), 11),
            ('BOTTOMPADDING', (0, 0), (-1, 0), 10),
            ('BACKGROUND', (0, 1), (-1, -1), colors.HexColor('#ECF0F1')),
            ('GRID', (0, 0), (-1, -1), 1, colors.black),
            ('FONTNAME', (0, 0), (0, -1), 'Helvetica-Bold'),
        ]))
        elements.append(summary_table)
        elements.append(Spacer(1, 0.2*inch))
        
        # Charts
        if with_charts and MATPLOTLIB_AVAILABLE:
            chart_files = self.generate_charts()
            if chart_files:
                elements.append(PageBreak())
                elements.append(Paragraph("Visual Analysis", heading_style))
                for chart_file in chart_files:
                    if chart_file and chart_file.exists():
                        img = Image(str(chart_file), width=9*inch, height=4.5*inch)
                        elements.append(img)
                        elements.append(Spacer(1, 0.1*inch))
                elements.append(PageBreak())
        
        # Detailed Results Table (Landscape friendly)
        elements.append(Paragraph("Detailed Results", heading_style))
        
        # Create detailed table with all metrics
        table_data = [
            ['File', 'Type', 'Orig\n(MB)', 'OpenZL\n(MB)', 'Zstd\n(MB)', 'O Ratio', 'Z Ratio', 
             'O Duration', 'Z Duration', 'O CPU', 'Z CPU', 'O Mem', 'Z Mem', 'Winner']
        ]
        
        for r in self.results:
            ozl = r['openzl']
            zst = r['zstd']
            
            # Determine winner for this file
            if ozl.get('size_mb', 9999) < zst.get('size_mb', 9999):
                winner_file = 'OpenZL'
                winner_color = colors.HexColor('#27AE60')
            else:
                winner_file = 'Zstd'
                winner_color = colors.HexColor('#E74C3C')
            
            row = [
                r['filename'][:20],
                r['type'],
                f"{r['original_mb']:.0f}",
                f"{ozl.get('size_mb', 0):.1f}",
                f"{zst.get('size_mb', 0):.1f}",
                f"{ozl.get('ratio', 0):.2f}x",
                f"{zst.get('ratio', 0):.2f}x",
                f"{ozl.get('duration_ms', 0):,}ms" if ozl.get('duration_ms', 0) > 0 else '-',
                f"{zst.get('duration_ms', 0):,}ms" if zst.get('duration_ms', 0) > 0 else '-',
                f"{ozl.get('cpu_time_s', 0):.1f}s" if ozl.get('cpu_time_s', 0) > 0 else '-',
                f"{zst.get('cpu_time_s', 0):.1f}s" if zst.get('cpu_time_s', 0) > 0 else '-',
                f"{ozl.get('memory_mb', 0):.0f}" if ozl.get('memory_mb', 0) > 0 else '-',
                f"{zst.get('memory_mb', 0):.0f}" if zst.get('memory_mb', 0) > 0 else '-',
                winner_file
            ]
            table_data.append(row)
        
        # Add totals row
        total_orig = sum(r['original_mb'] for r in self.results)
        total_ozl = sum(r['openzl']['size_mb'] for r in self.results)
        total_zst = sum(r['zstd']['size_mb'] for r in self.results)
        
        table_data.append([
            '<b>TOTAL</b>', '',
            f'<b>{total_orig:.0f}</b>',
            f'<b>{total_ozl:.1f}</b>',
            f'<b>{total_zst:.1f}</b>',
            f'<b>{total_orig/total_ozl:.2f}x</b>',
            f'<b>{total_orig/total_zst:.2f}x</b>',
            '', '', '', '', '', '', ''
        ])
        
        # Create table with appropriate column widths
        col_widths = [1.6*inch, 0.6*inch, 0.6*inch, 0.7*inch, 0.7*inch, 
                      0.6*inch, 0.6*inch, 0.7*inch, 0.7*inch, 0.6*inch, 
                      0.6*inch, 0.5*inch, 0.5*inch, 0.7*inch]
        
        t = Table(table_data, colWidths=col_widths, repeatRows=1)
        t.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#2980B9')),
            ('TEXTCOLOR', (0, 0), (-1, 0), colors.whitesmoke),
            ('ALIGN', (0, 0), (-1, -1), 'CENTER'),
            ('FONTNAME', (0, 0), (-1, 0), 'Helvetica-Bold'),
            ('FONTSIZE', (0, 0), (-1, 0), 9),
            ('BOTTOMPADDING', (0, 0), (-1, 0), 8),
            ('BACKGROUND', (0, 1), (-1, -2), colors.HexColor('#F8F9FA')),
            ('BACKGROUND', (0, -1), (-1, -1), colors.HexColor('#D5F4E6')),
            ('FONTNAME', (0, -1), (-1, -1), 'Helvetica-Bold'),
            ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
            ('FONTSIZE', (0, 1), (-1, -1), 8),
            ('VALIGN', (0, 0), (-1, -1), 'MIDDLE'),
        ]))
        elements.append(t)
        
        # Build PDF
        doc.build(elements)
        
        print(f"\n✅ Detailed PDF report generated: {output_file}")
        print(f"   File size: {output_file.stat().st_size / 1024:.1f} KB")
        return True


def main():
    import argparse
    
    parser = argparse.ArgumentParser(description='Generate detailed compression benchmark report')
    parser.add_argument('log_file', nargs='?', help='Benchmark log file')
    parser.add_argument('--no-charts', action='store_true', help='Skip chart generation')
    parser.add_argument('--output-dir', default='reports', help='Output directory')
    
    args = parser.parse_args()
    
    print("=" * 60)
    print("Detailed Compression Benchmark Report Generator")
    print("=" * 60)
    
    generator = DetailedReportGenerator(output_dir=args.output_dir)
    
    # Try to parse log file or collect from files
    if args.log_file and os.path.exists(args.log_file):
        print(f"\nParsing log file: {args.log_file}")
        with open(args.log_file, 'r') as f:
            success = generator.parse_benchmark_output(f.read())
    else:
        print("\nCollecting data from output directories...")
        success = generator.collect_from_files()
    
    if not success or not generator.results:
        print("\n❌ Error: No data found!")
        print("   Please run the benchmark first")
        sys.exit(1)
    
    print(f"\n✓ Collected data for {len(generator.results)} files")
    
    # Generate report
    print("\nGenerating detailed PDF report...")
    generator.generate_pdf(with_charts=not args.no_charts)
    
    print("\n" + "=" * 60)
    print("Done!")
    print("=" * 60)


if __name__ == '__main__':
    main()
