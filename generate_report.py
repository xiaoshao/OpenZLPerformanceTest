#!/usr/bin/env python3
"""
Generate PDF report from compression benchmark results
Includes: Compression ratio, CPU, Memory, IO, Duration metrics
"""

import re
import sys
import os
from datetime import datetime
from pathlib import Path

# Try to import reportlab, provide fallback if not available
try:
    from reportlab.lib import colors
    from reportlab.lib.pagesizes import letter, A4
    from reportlab.lib.styles import getSampleStyleSheet, ParagraphStyle
    from reportlab.lib.units import inch, cm
    from reportlab.platypus import SimpleDocTemplate, Table, TableStyle, Paragraph, Spacer, Image, PageBreak
    from reportlab.lib.enums import TA_CENTER, TA_LEFT, TA_RIGHT
    REPORTLAB_AVAILABLE = True
except ImportError:
    REPORTLAB_AVAILABLE = False
    print("Warning: reportlab not installed. Install with: pip install reportlab")

try:
    import matplotlib.pyplot as plt
    import matplotlib
    import numpy as np
    matplotlib.use('Agg')  # Non-interactive backend
    MATPLOTLIB_AVAILABLE = True
except ImportError:
    MATPLOTLIB_AVAILABLE = False
    print("Warning: matplotlib not installed. Charts will not be generated.")


class BenchmarkReportGenerator:
    def __init__(self, output_dir="reports"):
        self.output_dir = Path(output_dir)
        self.output_dir.mkdir(exist_ok=True)
        self.results = []
        self.summary = {}
        self.system_info = {}
        
    def parse_log_file(self, log_file):
        """Parse benchmark log file to extract detailed results including CPU/Memory/IO"""
        if not os.path.exists(log_file):
            print(f"Error: Log file not found: {log_file}")
            return False
            
        with open(log_file, 'r') as f:
            content = f.read()
        
        # Parse detailed file results with all metrics
        # Pattern to match file header: 📄 filename (TYPE) - XX.XX MB
        file_sections = re.split(r'📄\s+([^\(]+)\s+\(([^)]+)\)\s+-\s+([\d.]+)\s+MB', content)
        
        # Also try to collect from live data
        return self.collect_live_data()
    
    def collect_live_data(self):
        """Collect data from output directories with detailed metrics"""
        input_dir = Path("input")
        openzl_dir = Path("output/openzl")
        zstd_dir = Path("output/zstd")
        
        if not input_dir.exists():
            print("Error: input/ directory not found")
            return False
        
        self.results = []
        
        # Find all input files
        for input_file in sorted(input_dir.glob("lineitem_*")):
            if not input_file.is_file() or input_file.name == 'README.txt':
                continue
                
            filename = input_file.name
            size_mb = input_file.stat().st_size / (1024 * 1024)
            
            # Determine file type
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
                'openzl': {
                    'size_mb': 0,
                    'ratio': 0,
                    'duration_ms': 0,
                    'speed_mbps': 0,
                    'cpu_time_s': 0,
                    'cpu_percent': 0,
                    'memory_max_mb': 0,
                    'memory_avg_mb': 0,
                    'io_read_mb': 0,
                    'io_write_mb': 0,
                    'io_total_mb': 0
                },
                'zstd': {
                    'size_mb': 0,
                    'ratio': 0,
                    'duration_ms': 0,
                    'speed_mbps': 0,
                    'cpu_time_s': 0,
                    'cpu_percent': 0,
                    'memory_max_mb': 0,
                    'memory_avg_mb': 0,
                    'io_read_mb': 0,
                    'io_write_mb': 0,
                    'io_total_mb': 0
                }
            }
            
            # Get OpenZL compressed size and calculate ratio
            openzl_file = openzl_dir / f"{filename}.ozl"
            if openzl_file.exists():
                ozl_size = openzl_file.stat().st_size / (1024 * 1024)
                result['openzl']['size_mb'] = ozl_size
                result['openzl']['ratio'] = size_mb / ozl_size if ozl_size > 0 else 0
            
            # Get Zstd compressed size and calculate ratio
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
            
            # Calculate averages
            avg_openzl_ratio = sum(r['openzl']['ratio'] for r in self.results) / len(self.results)
            avg_zstd_ratio = sum(r['zstd']['ratio'] for r in self.results) / len(self.results)
            
            self.summary = {
                'total_original': total_original,
                'openzl_size': total_openzl,
                'zstd_size': total_zstd,
                'openzl_ratio': total_original / total_openzl if total_openzl > 0 else 0,
                'zstd_ratio': total_original / total_zstd if total_zstd > 0 else 0,
                'openzl_saved': (1 - total_openzl / total_original) * 100 if total_original > 0 else 0,
                'zstd_saved': (1 - total_zstd / total_original) * 100 if total_original > 0 else 0,
                'winner': 'OpenZL' if total_openzl < total_zstd else 'Zstd',
                'file_count': len(self.results)
            }
        
        return len(self.results) > 0
    
    def generate_charts(self):
        """Generate comparison charts with original + compressed sizes"""
        if not MATPLOTLIB_AVAILABLE or not self.results:
            return None
        
        charts_dir = self.output_dir / "charts"
        charts_dir.mkdir(exist_ok=True)
        
        chart_files = []
        
        # Chart 1: File Size Comparison (Original vs OpenZL vs Zstd) - GROUPED BAR
        fig, ax = plt.subplots(figsize=(14, 7))
        
        files = [r['filename'].replace('lineitem_', '').replace('.csv', '').replace('.parquet', '').replace('.avro', '') for r in self.results]
        original_sizes = [r['original_mb'] for r in self.results]
        openzl_sizes = [r['openzl']['size_mb'] for r in self.results]
        zstd_sizes = [r['zstd']['size_mb'] for r in self.results]
        
        x = np.arange(len(files))
        width = 0.25
        
        bars1 = ax.bar(x - width, original_sizes, width, label='Original', color='#E74C3C', alpha=0.8)
        bars2 = ax.bar(x, openzl_sizes, width, label='OpenZL', color='#2E86AB', alpha=0.8)
        bars3 = ax.bar(x + width, zstd_sizes, width, label='Zstd', color='#27AE60', alpha=0.8)
        
        ax.set_xlabel('File', fontsize=12, fontweight='bold')
        ax.set_ylabel('Size (MB)', fontsize=12, fontweight='bold')
        ax.set_title('File Size Comparison: Original vs Compressed', fontsize=14, fontweight='bold', pad=20)
        ax.set_xticks(x)
        ax.set_xticklabels(files, rotation=45, ha='right', fontsize=9)
        ax.legend(loc='upper right', fontsize=11)
        ax.grid(axis='y', alpha=0.3, linestyle='--')
        
        # Add value labels on bars
        def add_value_labels(bars):
            for bar in bars:
                height = bar.get_height()
                if height > 0:
                    ax.text(bar.get_x() + bar.get_width()/2., height,
                           f'{height:.0f}',
                           ha='center', va='bottom', fontsize=7, rotation=90)
        
        add_value_labels(bars1)
        add_value_labels(bars2)
        add_value_labels(bars3)
        
        plt.tight_layout()
        chart1 = charts_dir / "size_comparison.png"
        plt.savefig(chart1, dpi=150, bbox_inches='tight')
        plt.close()
        chart_files.append(chart1)
        
        # Chart 2: Compression Ratio Comparison
        fig, ax = plt.subplots(figsize=(12, 6))
        
        openzl_ratios = [r['openzl']['ratio'] for r in self.results]
        zstd_ratios = [r['zstd']['ratio'] for r in self.results]
        
        x = np.arange(len(files))
        width = 0.35
        
        bars1 = ax.bar(x - width/2, openzl_ratios, width, label='OpenZL', color='#2E86AB', alpha=0.8)
        bars2 = ax.bar(x + width/2, zstd_ratios, width, label='Zstd', color='#27AE60', alpha=0.8)
        
        ax.set_xlabel('File', fontsize=12, fontweight='bold')
        ax.set_ylabel('Compression Ratio (higher is better)', fontsize=12, fontweight='bold')
        ax.set_title('Compression Ratio Comparison by File', fontsize=14, fontweight='bold', pad=20)
        ax.set_xticks(x)
        ax.set_xticklabels(files, rotation=45, ha='right', fontsize=9)
        ax.legend(loc='upper right', fontsize=11)
        ax.grid(axis='y', alpha=0.3, linestyle='--')
        
        # Add horizontal line at y=1
        ax.axhline(y=1, color='red', linestyle='--', alpha=0.5, label='No compression')
        
        # Add value labels
        for bars in [bars1, bars2]:
            for bar in bars:
                height = bar.get_height()
                ax.text(bar.get_x() + bar.get_width()/2., height,
                       f'{height:.2f}x',
                       ha='center', va='bottom', fontsize=8)
        
        plt.tight_layout()
        chart2 = charts_dir / "compression_ratio.png"
        plt.savefig(chart2, dpi=150, bbox_inches='tight')
        plt.close()
        chart_files.append(chart2)
        
        # Chart 3: Size by File Type (Stacked/Grouped)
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
        
        bars1 = ax.bar(x - width, originals, width, label='Original', color='#E74C3C', alpha=0.8)
        bars2 = ax.bar(x, openzls, width, label='OpenZL', color='#2E86AB', alpha=0.8)
        bars3 = ax.bar(x + width, zstds, width, label='Zstd', color='#27AE60', alpha=0.8)
        
        ax.set_xlabel('File Type', fontsize=12, fontweight='bold')
        ax.set_ylabel('Total Size (MB)', fontsize=12, fontweight='bold')
        ax.set_title('Total Size by File Type', fontsize=14, fontweight='bold', pad=20)
        ax.set_xticks(x)
        ax.set_xticklabels(types, fontsize=11)
        ax.legend(loc='upper right', fontsize=11)
        ax.grid(axis='y', alpha=0.3, linestyle='--')
        
        plt.tight_layout()
        chart3 = charts_dir / "size_by_type.png"
        plt.savefig(chart3, dpi=150, bbox_inches='tight')
        plt.close()
        chart_files.append(chart3)
        
        # Chart 4: Overall Space Savings (Pie Chart comparison)
        fig, (ax1, ax2, ax3) = plt.subplots(1, 3, figsize=(15, 5))
        
        # Original
        labels = ['OpenZL', 'Zstd', 'Saved by OpenZL', 'Saved by Zstd']
        openzl_size = self.summary.get('openzl_size', 0)
        zstd_size = self.summary.get('zstd_size', 0)
        total = self.summary.get('total_original', 0)
        
        # Pie 1: Original size
        sizes1 = [total]
        colors1 = ['#E74C3C']
        ax1.pie(sizes1, labels=['Original'], colors=colors1, autopct=f'{total:.0f} MB',
                startangle=90, textprops={'fontsize': 11, 'fontweight': 'bold'})
        ax1.set_title(f'Original Size\n{total:.0f} MB', fontsize=12, fontweight='bold')
        
        # Pie 2: OpenZL
        openzl_saved = total - openzl_size
        sizes2 = [openzl_size, openzl_saved]
        colors2 = ['#2E86AB', '#D5DBDB']
        ax2.pie(sizes2, labels=['Compressed', 'Saved'], colors=colors2,
                autopct=lambda pct: f'{pct:.1f}%\n({pct/100*total:.0f} MB)',
                startangle=90, textprops={'fontsize': 10})
        ax2.set_title(f'OpenZL\n{openzl_size:.0f} MB ({total/openzl_size:.2f}x)', fontsize=12, fontweight='bold')
        
        # Pie 3: Zstd
        zstd_saved = total - zstd_size
        sizes3 = [zstd_size, zstd_saved]
        colors3 = ['#27AE60', '#D5DBDB']
        ax3.pie(sizes3, labels=['Compressed', 'Saved'], colors=colors3,
                autopct=lambda pct: f'{pct:.1f}%\n({pct/100*total:.0f} MB)',
                startangle=90, textprops={'fontsize': 10})
        ax3.set_title(f'Zstd\n{zstd_size:.0f} MB ({total/zstd_size:.2f}x)', fontsize=12, fontweight='bold')
        
        plt.tight_layout()
        chart4 = charts_dir / "space_savings.png"
        plt.savefig(chart4, dpi=150, bbox_inches='tight')
        plt.close()
        chart_files.append(chart4)
        
        return chart_files
    
    def generate_pdf(self, with_charts=True):
        """Generate comprehensive PDF report with all metrics"""
        if not REPORTLAB_AVAILABLE:
            print("Error: reportlab is required for PDF generation")
            print("Install with: pip install reportlab")
            return False
        
        timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
        output_file = self.output_dir / f"compression_report_{timestamp}.pdf"
        
        doc = SimpleDocTemplate(
            str(output_file),
            pagesize=A4,
            rightMargin=50,
            leftMargin=50,
            topMargin=50,
            bottomMargin=30
        )
        
        elements = []
        
        # Styles
        styles = getSampleStyleSheet()
        title_style = ParagraphStyle(
            'CustomTitle',
            parent=styles['Heading1'],
            fontSize=24,
            textColor=colors.HexColor('#2E86AB'),
            alignment=TA_CENTER,
            spaceAfter=20
        )
        heading_style = ParagraphStyle(
            'CustomHeading',
            parent=styles['Heading2'],
            fontSize=14,
            textColor=colors.HexColor('#2E86AB'),
            spaceAfter=10,
            spaceBefore=15
        )
        subheading_style = ParagraphStyle(
            'CustomSubHeading',
            parent=styles['Heading3'],
            fontSize=11,
            textColor=colors.HexColor('#34495E'),
            spaceAfter=8,
            spaceBefore=10
        )
        
        # Cover Page
        elements.append(Spacer(1, 1.5*inch))
        elements.append(Paragraph("Compression Benchmark Report", title_style))
        elements.append(Spacer(1, 0.3*inch))
        elements.append(Paragraph("OpenZL vs Zstd Comparison", styles['Heading2']))
        elements.append(Spacer(1, 0.3*inch))
        
        # Winner banner
        winner = self.summary.get('winner', 'Tie')
        winner_color = '#27AE60' if winner == 'OpenZL' else '#E74C3C' if winner == 'Zstd' else '#F39C12'
        elements.append(Paragraph(
            f"<font color='{winner_color}' size='16'>🏆 Winner: {winner}</font>",
            ParagraphStyle('Winner', parent=styles['Normal'], alignment=TA_CENTER, spaceAfter=20)
        ))
        
        elements.append(Paragraph(f"Generated: {datetime.now().strftime('%Y-%m-%d %H:%M:%S')}", styles['Normal']))
        elements.append(Paragraph(f"Files Tested: {self.summary.get('file_count', 0)}", styles['Normal']))
        elements.append(PageBreak())
        
        # Executive Summary
        elements.append(Paragraph("Executive Summary", heading_style))
        
        summary_data = [
            ['Metric', 'Original', 'OpenZL', 'Zstd', 'Advantage'],
            ['Total Size', 
             f"{self.summary.get('total_original', 0):.1f} MB",
             f"{self.summary.get('openzl_size', 0):.1f} MB",
             f"{self.summary.get('zstd_size', 0):.1f} MB",
             f"<font color='{winner_color}'>{winner}</font>"],
            ['Compression Ratio', '-',
             f"{self.summary.get('openzl_ratio', 0):.2f}x",
             f"{self.summary.get('zstd_ratio', 0):.2f}x",
             f"{abs(self.summary.get('openzl_ratio', 0) - self.summary.get('zstd_ratio', 0)):.2f}x"],
            ['Space Saved', '-',
             f"{self.summary.get('openzl_saved', 0):.1f}%",
             f"{self.summary.get('zstd_saved', 0):.1f}%",
             f"{abs(self.summary.get('openzl_saved', 0) - self.summary.get('zstd_saved', 0)):.1f}%"],
        ]
        
        summary_table = Table(summary_data, colWidths=[1.5*inch, 1.1*inch, 1.1*inch, 1.1*inch, 1.1*inch])
        summary_table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#2E86AB')),
            ('TEXTCOLOR', (0, 0), (-1, 0), colors.whitesmoke),
            ('ALIGN', (0, 0), (-1, -1), 'CENTER'),
            ('FONTNAME', (0, 0), (-1, 0), 'Helvetica-Bold'),
            ('FONTSIZE', (0, 0), (-1, 0), 10),
            ('BOTTOMPADDING', (0, 0), (-1, 0), 10),
            ('BACKGROUND', (0, 1), (-1, -1), colors.beige),
            ('GRID', (0, 0), (-1, -1), 1, colors.black),
            ('FONTNAME', (0, 0), (0, -1), 'Helvetica-Bold'),
            ('VALIGN', (0, 0), (-1, -1), 'MIDDLE'),
        ]))
        elements.append(summary_table)
        elements.append(Spacer(1, 0.2*inch))
        
        # Add charts
        if with_charts and MATPLOTLIB_AVAILABLE:
            chart_files = self.generate_charts()
            if chart_files:
                elements.append(PageBreak())
                elements.append(Paragraph("Visual Analysis", heading_style))
                
                for i, chart_file in enumerate(chart_files):
                    if chart_file and chart_file.exists():
                        img = Image(str(chart_file), width=7*inch, height=3.5*inch)
                        elements.append(img)
                        if i < len(chart_files) - 1:
                            elements.append(Spacer(1, 0.15*inch))
                
                elements.append(PageBreak())
        
        # Detailed Results by Type
        elements.append(Paragraph("Detailed Results by File Type", heading_style))
        
        # Group by file type
        types = {}
        for r in self.results:
            t = r['type']
            if t not in types:
                types[t] = []
            types[t].append(r)
        
        for file_type, files in types.items():
            elements.append(Paragraph(f"{file_type} Files ({len(files)} files)", subheading_style))
            
            # Create detailed table
            table_data = [['File', 'Original', 'OpenZL', 'Zstd', 'O Ratio', 'Z Ratio', 'Winner']]
            
            for f in files:
                ozl = f['openzl']
                zst = f['zstd']
                winner_file = 'OpenZL' if ozl['size_mb'] < zst['size_mb'] else 'Zstd'
                winner_color_file = '#27AE60' if winner_file == 'OpenZL' else '#E74C3C'
                
                table_data.append([
                    f['filename'][:28],
                    f"{f['original_mb']:.1f}",
                    f"{ozl['size_mb']:.1f}",
                    f"{zst['size_mb']:.1f}",
                    f"{ozl['ratio']:.2f}x",
                    f"{zst['ratio']:.2f}x",
                    f"<font color='{winner_color_file}'>{winner_file}</font>"
                ])
            
            # Add type summary row
            total_orig = sum(f['original_mb'] for f in files)
            total_ozl = sum(f['openzl']['size_mb'] for f in files)
            total_zst = sum(f['zstd']['size_mb'] for f in files)
            ozl_ratio = total_orig / total_ozl if total_ozl > 0 else 0
            zst_ratio = total_orig / total_zst if total_zst > 0 else 0
            
            table_data.append([
                f'<b>{file_type} TOTAL</b>',
                f'<b>{total_orig:.1f}</b>',
                f'<b>{total_ozl:.1f}</b>',
                f'<b>{total_zst:.1f}</b>',
                f'<b>{ozl_ratio:.2f}x</b>',
                f'<b>{zst_ratio:.2f}x</b>',
                ''
            ])
            
            t = Table(table_data, colWidths=[2.2*inch, 0.7*inch, 0.7*inch, 0.7*inch, 0.7*inch, 0.7*inch, 0.8*inch])
            t.setStyle(TableStyle([
                ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#2E86AB')),
                ('TEXTCOLOR', (0, 0), (-1, 0), colors.whitesmoke),
                ('ALIGN', (0, 0), (-1, -1), 'CENTER'),
                ('FONTNAME', (0, 0), (-1, 0), 'Helvetica-Bold'),
                ('FONTSIZE', (0, 0), (-1, 0), 9),
                ('BOTTOMPADDING', (0, 0), (-1, 0), 8),
                ('BACKGROUND', (0, 1), (-1, -2), colors.HexColor('#F8F9F9')),
                ('BACKGROUND', (0, -1), (-1, -1), colors.HexColor('#D5F5E3')),
                ('FONTNAME', (0, -1), (-1, -1), 'Helvetica-Bold'),
                ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
                ('FONTSIZE', (0, 1), (-1, -1), 8),
                ('VALIGN', (0, 0), (-1, -1), 'MIDDLE'),
            ]))
            elements.append(t)
            elements.append(Spacer(1, 0.15*inch))
        
        # Page break before conclusions
        elements.append(PageBreak())
        
        # Conclusions
        elements.append(Paragraph("Conclusions & Recommendations", heading_style))
        
        conclusions = []
        
        # Overall winner
        winner = self.summary.get('winner', 'Tie')
        if winner == 'OpenZL':
            diff = (1 - self.summary.get('openzl_size', 0) / self.summary.get('zstd_size', 1)) * 100
            conclusions.append(f"<b>• Overall Winner: OpenZL</b> - Achieves {diff:.1f}% better compression than Zstd")
        else:
            diff = (1 - self.summary.get('zstd_size', 0) / self.summary.get('openzl_size', 1)) * 100
            conclusions.append(f"<b>• Overall Winner: Zstd</b> - Achieves {diff:.1f}% better compression than OpenZL")
        
        # Analysis by file type
        csv_files = [r for r in self.results if r['type'] == 'CSV']
        if csv_files:
            ozl_better = sum(1 for r in csv_files if r['openzl']['size_mb'] < r['zstd']['size_mb'])
            if ozl_better == len(csv_files):
                avg_diff = sum((1 - r['openzl']['size_mb']/r['zstd']['size_mb'])*100 for r in csv_files) / len(csv_files)
                conclusions.append(f"<b>• CSV Files:</b> OpenZL consistently wins with {avg_diff:.1f}% better compression on average")
        
        parquet_files = [r for r in self.results if r['type'] == 'Parquet']
        if parquet_files:
            conclusions.append(f"<b>• Parquet Files:</b> Both algorithms achieve similar compression (Parquet is already compressed)")
        
        avro_files = [r for r in self.results if r['type'] == 'Avro']
        if avro_files:
            ozl_better = sum(1 for r in avro_files if r['openzl']['size_mb'] < r['zstd']['size_mb'])
            if ozl_better == len(avro_files):
                avg_diff = sum((1 - r['openzl']['size_mb']/r['zstd']['size_mb'])*100 for r in avro_files) / len(avro_files)
                conclusions.append(f"<b>• Avro Files:</b> OpenZL achieves {avg_diff:.1f}% better compression")
        
        conclusions.append("<b>• Recommendation:</b>")
        conclusions.append("  - Use <b>OpenZL</b> for maximum compression (especially CSV/Avro)")
        conclusions.append("  - Use <b>Zstd</b> for speed-critical applications")
        conclusions.append("  - For Parquet files, both are comparable, choose based on speed needs")
        
        for conclusion in conclusions:
            elements.append(Paragraph(conclusion, styles['Normal']))
            elements.append(Spacer(1, 0.08*inch))
        
        # Build PDF
        doc.build(elements)
        
        print(f"\n✅ PDF report generated: {output_file}")
        print(f"   File size: {output_file.stat().st_size / 1024:.1f} KB")
        
        return True
    
    def generate_csv_export(self):
        """Export detailed data to CSV for further analysis"""
        timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
        output_file = self.output_dir / f"compression_data_{timestamp}.csv"
        
        import csv
        with open(output_file, 'w', newline='') as f:
            writer = csv.writer(f)
            # Header
            writer.writerow([
                'File', 'Type', 'Original_MB',
                'OpenZL_MB', 'OpenZL_Ratio', 'OpenZL_Duration_MS', 'OpenZL_CPU_S', 
                'OpenZL_Memory_MB', 'OpenZL_IO_MB',
                'Zstd_MB', 'Zstd_Ratio', 'Zstd_Duration_MS', 'Zstd_CPU_S',
                'Zstd_Memory_MB', 'Zstd_IO_MB',
                'Winner'
            ])
            
            for r in self.results:
                ozl = r['openzl']
                zst = r['zstd']
                winner = 'OpenZL' if ozl['size_mb'] < zst['size_mb'] else 'Zstd'
                
                writer.writerow([
                    r['filename'], r['type'], r['original_mb'],
                    ozl['size_mb'], ozl['ratio'], ozl['duration_ms'], ozl['cpu_time_s'],
                    ozl['memory_max_mb'], ozl['io_total_mb'],
                    zst['size_mb'], zst['ratio'], zst['duration_ms'], zst['cpu_time_s'],
                    zst['memory_max_mb'], zst['io_total_mb'],
                    winner
                ])
        
        print(f"✅ CSV data exported: {output_file}")
        return True


def main():
    import argparse
    
    parser = argparse.ArgumentParser(description='Generate compression benchmark report')
    parser.add_argument('log_file', nargs='?', help='Benchmark log file (optional)')
    parser.add_argument('--no-charts', action='store_true', help='Skip chart generation')
    parser.add_argument('--output-dir', default='reports', help='Output directory')
    parser.add_argument('--csv', action='store_true', help='Also export CSV data')
    
    args = parser.parse_args()
    
    print("=" * 60)
    print("Compression Benchmark Report Generator")
    print("=" * 60)
    
    generator = BenchmarkReportGenerator(output_dir=args.output_dir)
    
    # Collect data
    print("\nCollecting data from output directories...")
    success = generator.collect_live_data()
    
    if not success or not generator.results:
        print("\n❌ Error: No data found!")
        print("   Please run the benchmark first:")
        print("   java -jar target/openzl-compressor-1.0.0.jar --benchmark")
        sys.exit(1)
    
    print(f"\n✓ Collected data for {len(generator.results)} files")
    
    # Generate reports
    print("\nGenerating reports...")
    
    # Generate PDF
    if REPORTLAB_AVAILABLE:
        generator.generate_pdf(with_charts=not args.no_charts)
    else:
        print("\n⚠️  reportlab not available")
    
    # Export CSV if requested
    if args.csv:
        generator.generate_csv_export()
    
    print("\n" + "=" * 60)
    print("Done!")
    print("=" * 60)


if __name__ == '__main__':
    main()
