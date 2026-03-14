package com.openzl;

import com.openzl.compress.FallbackCompressor;
import com.openzl.compress.OpenZLCompressor;
import com.openzl.compress.ZstdCompressor;
import com.openzl.util.SystemMonitor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.*;
import java.text.DecimalFormat;
import java.util.*;

/**
 * Advanced Compression Benchmark with detailed resource monitoring
 * Compares OpenZL vs Zstd with CPU, Memory, and IO metrics
 */
public class AdvancedCompressionBenchmark {
    
    private static final Logger logger = LoggerFactory.getLogger(AdvancedCompressionBenchmark.class);
    
    private final Path inputDir;
    private final Path openzlOutputDir;
    private final Path zstdOutputDir;
    private final String filePattern;
    
    public AdvancedCompressionBenchmark(String inputDir, String filePattern) {
        this.inputDir = Paths.get(inputDir).toAbsolutePath().normalize();
        this.openzlOutputDir = this.inputDir.getParent().resolve("output/openzl");
        this.zstdOutputDir = this.inputDir.getParent().resolve("output/zstd");
        this.filePattern = filePattern;
        
        logger.info("Advanced Compression Benchmark initialized:");
        logger.info("  Input:  {}", this.inputDir);
        logger.info("  OpenZL: {}", this.openzlOutputDir);
        logger.info("  Zstd:   {}", this.zstdOutputDir);
        logger.info("  Pattern: {}", this.filePattern);
    }
    
    /**
     * Run comprehensive benchmark
     */
    public BenchmarkReport run() throws IOException, OpenZLException {
        // Find all matching files
        List<Path> files = findFiles();
        if (files.isEmpty()) {
            logger.warn("No files found matching pattern '{}' in {}", filePattern, inputDir);
            return new BenchmarkReport(Collections.emptyList());
        }
        
        logger.info("Found {} files to benchmark", files.size());
        
        // Create output directories
        Files.createDirectories(openzlOutputDir);
        Files.createDirectories(zstdOutputDir);
        
        // Run benchmarks
        List<FileBenchmarkResult> results = new ArrayList<>();
        
        for (Path file : files) {
            FileBenchmarkResult result = benchmarkFile(file);
            results.add(result);
        }
        
        return new BenchmarkReport(results);
    }
    
    /**
     * Benchmark a single file with both compressors and collect resource metrics
     */
    private FileBenchmarkResult benchmarkFile(Path inputFile) {
        String fileName = inputFile.getFileName().toString();
        String fileType = getFileType(fileName);
        
        logger.info("\n========================================");
        logger.info("Benchmarking: {} (Type: {})", fileName, fileType);
        
        long originalSize;
        try {
            originalSize = Files.size(inputFile);
        } catch (IOException e) {
            logger.error("Failed to get file size: {}", fileName);
            return null;
        }
        
        // Benchmark OpenZL
        CompressorBenchmarkResult openzlResult = runOpenZLBenchmark(inputFile);
        
        // Benchmark Zstd
        CompressorBenchmarkResult zstdResult = runZstdBenchmark(inputFile);
        
        return new FileBenchmarkResult(fileName, fileType, originalSize, openzlResult, zstdResult);
    }
    
    /**
     * Run OpenZL benchmark with resource monitoring
     */
    private CompressorBenchmarkResult runOpenZLBenchmark(Path inputFile) {
        String fileName = inputFile.getFileName().toString();
        Path outputFile = openzlOutputDir.resolve(fileName + ".ozl");
        
        CompressorBenchmarkResult.Builder builder = new CompressorBenchmarkResult.Builder("OpenZL");
        
        try (SystemMonitor monitor = new SystemMonitor()) {
            long startTime = System.currentTimeMillis();
            monitor.start();
            
            try {
                // Try OpenZL native first
                try (OpenZLCompressor compressor = new OpenZLCompressor()) {
                    var result = compressor.compressFile(inputFile, outputFile);
                    long duration = System.currentTimeMillis() - startTime;
                    
                    SystemMonitor.ResourceMetrics resources = monitor.stop();
                    
                    return builder
                        .success(true)
                        .variant("Native")
                        .originalSize(result.originalSize())
                        .compressedSize(result.compressedSize())
                        .compressionRatio(result.compressionRatio())
                        .speedMBps(result.speedMBps())
                        .durationMs(duration)
                        .cpuTimeSeconds(resources.cpuTimeSeconds())
                        .cpuUsagePercent(resources.cpuUsagePercent())
                        .memoryMaxMB(resources.memoryMaxMB())
                        .memoryAvgMB(resources.memoryAvgMB())
                        .ioReadMB(resources.ioReadMB())
                        .ioWriteMB(resources.ioWriteMB())
                        .ioTotalMB(resources.ioTotalMB())
                        .build();
                }
            } catch (UnsatisfiedLinkError | NoClassDefFoundError | Exception e) {
                // Fall back to Java Deflate
                logger.warn("OpenZL native failed, using fallback: {}", e.getMessage());
                
                try (FallbackCompressor compressor = new FallbackCompressor()) {
                    var result = compressor.compressFile(inputFile, outputFile);
                    long duration = System.currentTimeMillis() - startTime;
                    
                    SystemMonitor.ResourceMetrics resources = monitor.stop();
                    
                    return builder
                        .success(true)
                        .variant("Fallback/Deflate")
                        .originalSize(result.originalSize())
                        .compressedSize(result.compressedSize())
                        .compressionRatio(result.compressionRatio())
                        .speedMBps(result.speedMBps())
                        .durationMs(duration)
                        .cpuTimeSeconds(resources.cpuTimeSeconds())
                        .cpuUsagePercent(resources.cpuUsagePercent())
                        .memoryMaxMB(resources.memoryMaxMB())
                        .memoryAvgMB(resources.memoryAvgMB())
                        .ioReadMB(resources.ioReadMB())
                        .ioWriteMB(resources.ioWriteMB())
                        .ioTotalMB(resources.ioTotalMB())
                        .build();
                }
            }
        } catch (Exception e) {
            logger.error("OpenZL benchmark failed: {}", e.getMessage());
            return builder.success(false).errorMessage(e.getMessage()).build();
        }
    }
    
    /**
     * Run Zstd benchmark with resource monitoring
     */
    private CompressorBenchmarkResult runZstdBenchmark(Path inputFile) {
        String fileName = inputFile.getFileName().toString();
        Path outputFile = zstdOutputDir.resolve(fileName + ".zst");
        
        CompressorBenchmarkResult.Builder builder = new CompressorBenchmarkResult.Builder("Zstd");
        
        try (SystemMonitor monitor = new SystemMonitor();
             ZstdCompressor compressor = new ZstdCompressor(3)) {
            
            long startTime = System.currentTimeMillis();
            monitor.start();
            
            var result = compressor.compressFile(inputFile, outputFile);
            long duration = System.currentTimeMillis() - startTime;
            
            SystemMonitor.ResourceMetrics resources = monitor.stop();
            
            return builder
                .success(true)
                .variant("Level 3")
                .originalSize(result.originalSize())
                .compressedSize(result.compressedSize())
                .compressionRatio(result.compressionRatio())
                .speedMBps(result.speedMBps())
                .durationMs(duration)
                .cpuTimeSeconds(resources.cpuTimeSeconds())
                .cpuUsagePercent(resources.cpuUsagePercent())
                .memoryMaxMB(resources.memoryMaxMB())
                .memoryAvgMB(resources.memoryAvgMB())
                .ioReadMB(resources.ioReadMB())
                .ioWriteMB(resources.ioWriteMB())
                .ioTotalMB(resources.ioTotalMB())
                .build();
                
        } catch (Exception e) {
            logger.error("Zstd benchmark failed: {}", e.getMessage());
            return builder.success(false).errorMessage(e.getMessage()).build();
        }
    }
    
    /**
     * Get file type from extension
     */
    private String getFileType(String fileName) {
        if (fileName.endsWith(".csv")) return "CSV";
        if (fileName.endsWith(".parquet")) return "Parquet";
        if (fileName.endsWith(".avro")) return "Avro";
        if (fileName.endsWith(".json")) return "JSON";
        return "Unknown";
    }
    
    /**
     * Find all matching files
     */
    private List<Path> findFiles() throws IOException {
        if (!Files.exists(inputDir)) {
            throw new IOException("Input directory does not exist: " + inputDir);
        }
        
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(inputDir, filePattern)) {
            for (Path entry : stream) {
                if (Files.isRegularFile(entry) && !Files.isHidden(entry)) {
                    files.add(entry);
                }
            }
        }
        
        return files.stream().sorted().toList();
    }
    
    // ==================== Data Classes ====================
    
    public record FileBenchmarkResult(
        String fileName,
        String fileType,
        long originalSize,
        CompressorBenchmarkResult openzlResult,
        CompressorBenchmarkResult zstdResult
    ) {}
    
    public record CompressorBenchmarkResult(
        String compressorName,
        String variant,
        boolean success,
        long originalSize,
        long compressedSize,
        double compressionRatio,
        double speedMBps,
        long durationMs,
        double cpuTimeSeconds,
        double cpuUsagePercent,
        double memoryMaxMB,
        double memoryAvgMB,
        double ioReadMB,
        double ioWriteMB,
        double ioTotalMB,
        String errorMessage
    ) {
        public static class Builder {
            private final String compressorName;
            private String variant = "";
            private boolean success = false;
            private long originalSize = 0;
            private long compressedSize = 0;
            private double compressionRatio = 0;
            private double speedMBps = 0;
            private long durationMs = 0;
            private double cpuTimeSeconds = 0;
            private double cpuUsagePercent = 0;
            private double memoryMaxMB = 0;
            private double memoryAvgMB = 0;
            private double ioReadMB = 0;
            private double ioWriteMB = 0;
            private double ioTotalMB = 0;
            private String errorMessage = null;
            
            public Builder(String compressorName) {
                this.compressorName = compressorName;
            }
            
            public Builder variant(String v) { this.variant = v; return this; }
            public Builder success(boolean s) { this.success = s; return this; }
            public Builder originalSize(long s) { this.originalSize = s; return this; }
            public Builder compressedSize(long s) { this.compressedSize = s; return this; }
            public Builder compressionRatio(double r) { this.compressionRatio = r; return this; }
            public Builder speedMBps(double s) { this.speedMBps = s; return this; }
            public Builder durationMs(long d) { this.durationMs = d; return this; }
            public Builder cpuTimeSeconds(double c) { this.cpuTimeSeconds = c; return this; }
            public Builder cpuUsagePercent(double c) { this.cpuUsagePercent = c; return this; }
            public Builder memoryMaxMB(double m) { this.memoryMaxMB = m; return this; }
            public Builder memoryAvgMB(double m) { this.memoryAvgMB = m; return this; }
            public Builder ioReadMB(double io) { this.ioReadMB = io; return this; }
            public Builder ioWriteMB(double io) { this.ioWriteMB = io; return this; }
            public Builder ioTotalMB(double io) { this.ioTotalMB = io; return this; }
            public Builder errorMessage(String e) { this.errorMessage = e; return this; }
            
            public CompressorBenchmarkResult build() {
                return new CompressorBenchmarkResult(
                    compressorName, variant, success, originalSize, compressedSize,
                    compressionRatio, speedMBps, durationMs, cpuTimeSeconds, cpuUsagePercent,
                    memoryMaxMB, memoryAvgMB, ioReadMB, ioWriteMB, ioTotalMB, errorMessage
                );
            }
        }
    }
    
    // ==================== Report Generation ====================
    
    public static class BenchmarkReport {
        private final List<FileBenchmarkResult> results;
        private final DecimalFormat df2 = new DecimalFormat("#,##0.00");
        private final DecimalFormat df1 = new DecimalFormat("#,##0.0");
        private final DecimalFormat intf = new DecimalFormat("#,##0");
        
        public BenchmarkReport(List<FileBenchmarkResult> results) {
            this.results = results;
        }
        
        public void printFullReport() {
            printHeader();
            printDetailedResults();
            printFormatSummary();
            printOverallSummary();
        }
        
        private void printHeader() {
            System.out.println("\n" + "=".repeat(120));
            System.out.println("                    ADVANCED COMPRESSION BENCHMARK - OpenZL vs Zstd");
            System.out.println("=".repeat(120));
            System.out.println("Metrics: Compression Ratio | Speed | Duration | CPU Time/Usage | Memory | IO (Read/Write)");
            System.out.println("=".repeat(120));
        }
        
        private void printDetailedResults() {
            for (FileBenchmarkResult result : results) {
                printFileResult(result);
            }
        }
        
        private void printFileResult(FileBenchmarkResult r) {
            double sizeMB = r.originalSize() / (1024.0 * 1024);
            
            System.out.println("\n" + "─".repeat(120));
            System.out.printf("📄 %s (%s) - %.2f MB%n", r.fileName(), r.fileType(), sizeMB);
            System.out.println("─".repeat(120));
            
            // Header
            System.out.printf("%-22s │ %6s │ %10s │ %8s │ %7s │ %8s │ %6s │ %12s │ %10s │ %10s%n",
                "Compressor", "Ratio", "Size", "Duration", "Speed", "CPU", "Mem", "IO Read", "IO Write", "IO Total");
            System.out.println("─".repeat(120));
            
            // OpenZL row
            if (r.openzlResult() != null) {
                printCompressorRow(r.openzlResult());
            }
            
            // Zstd row
            if (r.zstdResult() != null) {
                printCompressorRow(r.zstdResult());
            }
            
            // Comparison
            if (r.openzlResult() != null && r.openzlResult().success() && 
                r.zstdResult() != null && r.zstdResult().success()) {
                printComparison(r.openzlResult(), r.zstdResult());
            }
        }
        
        private void printCompressorRow(CompressorBenchmarkResult r) {
            String name = r.compressorName() + (r.variant().isEmpty() ? "" : " (" + r.variant() + ")");
            String sizeStr = r.success() ? String.format("%s MB", df2.format(r.compressedSize() / (1024.0 * 1024))) : "N/A";
            
            System.out.printf("%-22s │ %6s │ %10s │ %8s │ %7s │ %8s │ %6s │ %12s │ %10s │ %10s%n",
                name,
                r.success() ? String.format("%.2fx", r.compressionRatio()) : "N/A",
                sizeStr,
                r.success() ? String.format("%,d ms", r.durationMs()) : "N/A",
                r.success() ? String.format("%.1f", r.speedMBps()) : "N/A",
                r.success() ? String.format("%.1fs/%.0f%%", r.cpuTimeSeconds(), r.cpuUsagePercent()) : "N/A",
                r.success() ? String.format("%.0fMB", r.memoryMaxMB()) : "N/A",
                r.success() ? String.format("%.1f MB", r.ioReadMB()) : "N/A",
                r.success() ? String.format("%.1f MB", r.ioWriteMB()) : "N/A",
                r.success() ? String.format("%.1f MB", r.ioTotalMB()) : "N/A"
            );
        }
        
        private void printComparison(CompressorBenchmarkResult openzl, CompressorBenchmarkResult zstd) {
            System.out.println("─".repeat(120));
            
            // Size comparison
            double sizeDiff = (1 - (double) openzl.compressedSize() / zstd.compressedSize()) * 100;
            String sizeWinner = sizeDiff > 0 ? "OpenZL" : "Zstd";
            
            // Speed comparison
            double speedDiff = (openzl.speedMBps() / zstd.speedMBps() - 1) * 100;
            String speedWinner = speedDiff > 0 ? "OpenZL" : "Zstd";
            
            // Duration comparison
            double timeDiff = (1 - (double) openzl.durationMs() / zstd.durationMs()) * 100;
            String timeWinner = timeDiff > 0 ? "OpenZL" : "Zstd";
            
            // CPU comparison
            double cpuDiff = (1 - openzl.cpuTimeSeconds() / zstd.cpuTimeSeconds()) * 100;
            String cpuWinner = cpuDiff > 0 ? "OpenZL" : "Zstd";
            
            // Memory comparison
            double memDiff = (1 - openzl.memoryMaxMB() / zstd.memoryMaxMB()) * 100;
            String memWinner = memDiff > 0 ? "OpenZL" : "Zstd";
            
            System.out.printf("📊 Comparison: Size: %s by %.1f%% | Speed: %s by %.1f%% | Time: %s by %.1f%% | CPU: %s by %.1f%% | Memory: %s by %.1f%%%n",
                sizeWinner, Math.abs(sizeDiff),
                speedWinner, Math.abs(speedDiff),
                timeWinner, Math.abs(timeDiff),
                cpuWinner, Math.abs(cpuDiff),
                memWinner, Math.abs(memDiff)
            );
        }
        
        private void printFormatSummary() {
            System.out.println("\n" + "=".repeat(120));
            System.out.println("                              SUMMARY BY FILE FORMAT");
            System.out.println("=".repeat(120));
            
            // Group by file type
            Map<String, List<FileBenchmarkResult>> byType = new HashMap<>();
            for (FileBenchmarkResult r : results) {
                byType.computeIfAbsent(r.fileType(), k -> new ArrayList<>()).add(r);
            }
            
            // Print summary for each format
            for (Map.Entry<String, List<FileBenchmarkResult>> entry : byType.entrySet()) {
                printFormatStats(entry.getKey(), entry.getValue());
            }
        }
        
        private void printFormatStats(String format, List<FileBenchmarkResult> files) {
            System.out.println("\n📁 " + format + " Files (" + files.size() + " files)");
            System.out.println("─".repeat(120));
            
            // Aggregate stats
            long totalOriginal = 0;
            long totalOpenZL = 0, totalZstd = 0;
            double totalOpenZLTime = 0, totalZstdTime = 0;
            double totalOpenZLSpeed = 0, totalZstdSpeed = 0;
            double totalOpenZLCPU = 0, totalZstdCPU = 0;
            double totalOpenZLMem = 0, totalZstdMem = 0;
            double totalOpenZLIO = 0, totalZstdIO = 0;
            int count = 0;
            
            for (FileBenchmarkResult r : files) {
                totalOriginal += r.originalSize();
                
                if (r.openzlResult() != null && r.openzlResult().success()) {
                    totalOpenZL += r.openzlResult().compressedSize();
                    totalOpenZLTime += r.openzlResult().durationMs();
                    totalOpenZLSpeed += r.openzlResult().speedMBps();
                    totalOpenZLCPU += r.openzlResult().cpuTimeSeconds();
                    totalOpenZLMem += r.openzlResult().memoryMaxMB();
                    totalOpenZLIO += r.openzlResult().ioTotalMB();
                }
                
                if (r.zstdResult() != null && r.zstdResult().success()) {
                    totalZstd += r.zstdResult().compressedSize();
                    totalZstdTime += r.zstdResult().durationMs();
                    totalZstdSpeed += r.zstdResult().speedMBps();
                    totalZstdCPU += r.zstdResult().cpuTimeSeconds();
                    totalZstdMem += r.zstdResult().memoryMaxMB();
                    totalZstdIO += r.zstdResult().ioTotalMB();
                }
                count++;
            }
            
            double openzlRatio = totalOriginal / (double) totalOpenZL;
            double zstdRatio = totalOriginal / (double) totalZstd;
            
            System.out.printf("%-20s │ %12s │ %12s │ %12s │ %12s │ %12s │ %12s%n",
                "Compressor", "Size (MB)", "Ratio", "Avg Speed", "Total Time", "Avg CPU", "Avg Memory");
            System.out.println("─".repeat(120));
            
            System.out.printf("%-20s │ %12s │ %12.2fx │ %12.2f │ %12s │ %12.2fs │ %12.1fMB%n",
                "OpenZL",
                df2.format(totalOpenZL / (1024.0 * 1024)),
                openzlRatio,
                totalOpenZLSpeed / count,
                formatDuration((long) totalOpenZLTime),
                totalOpenZLCPU / count,
                totalOpenZLMem / count
            );
            
            System.out.printf("%-20s │ %12s │ %12.2fx │ %12.2f │ %12s │ %12.2fs │ %12.1fMB%n",
                "Zstd",
                df2.format(totalZstd / (1024.0 * 1024)),
                zstdRatio,
                totalZstdSpeed / count,
                formatDuration((long) totalZstdTime),
                totalZstdCPU / count,
                totalZstdMem / count
            );
            
            // Comparison
            System.out.println("─".repeat(120));
            double sizeWin = (1 - (double) totalOpenZL / totalZstd) * 100;
            double timeWin = (1 - totalOpenZLTime / totalZstdTime) * 100;
            double cpuWin = (1 - totalOpenZLCPU / totalZstdCPU) * 100;
            double memWin = (1 - totalOpenZLMem / totalZstdMem) * 100;
            
            System.out.printf("📈 OpenZL vs Zstd: Size: %+.1f%% | Time: %+.1f%% | CPU: %+.1f%% | Memory: %+.1f%%%n",
                sizeWin, timeWin, cpuWin, memWin);
        }
        
        private void printOverallSummary() {
            System.out.println("\n" + "=".repeat(120));
            System.out.println("                                  OVERALL SUMMARY");
            System.out.println("=".repeat(120));
            
            long totalOriginal = 0, totalOpenZL = 0, totalZstd = 0;
            long totalOpenZLTime = 0, totalZstdTime = 0;
            double totalOpenZLCPU = 0, totalZstdCPU = 0;
            double totalOpenZLMem = 0, totalZstdMem = 0;
            double totalOpenZLIO = 0, totalZstdIO = 0;
            int successCount = 0;
            
            for (FileBenchmarkResult r : results) {
                totalOriginal += r.originalSize();
                
                if (r.openzlResult() != null && r.openzlResult().success()) {
                    totalOpenZL += r.openzlResult().compressedSize();
                    totalOpenZLTime += r.openzlResult().durationMs();
                    totalOpenZLCPU += r.openzlResult().cpuTimeSeconds();
                    totalOpenZLMem += r.openzlResult().memoryMaxMB();
                    totalOpenZLIO += r.openzlResult().ioTotalMB();
                    successCount++;
                }
                
                if (r.zstdResult() != null && r.zstdResult().success()) {
                    totalZstd += r.zstdResult().compressedSize();
                    totalZstdTime += r.zstdResult().durationMs();
                    totalZstdCPU += r.zstdResult().cpuTimeSeconds();
                    totalZstdMem += r.zstdResult().memoryMaxMB();
                    totalZstdIO += r.zstdResult().ioTotalMB();
                }
            }
            
            double openzlRatio = totalOriginal / (double) totalOpenZL;
            double zstdRatio = totalOriginal / (double) totalZstd;
            double openzlSaved = (1 - (double) totalOpenZL / totalOriginal) * 100;
            double zstdSaved = (1 - (double) totalZstd / totalOriginal) * 100;
            
            System.out.printf("Files processed:     %d%n", results.size());
            System.out.printf("Successful:          %d/%d%n", successCount, results.size());
            System.out.println("─".repeat(120));
            System.out.printf("Total Original:      %s MB%n", df2.format(totalOriginal / (1024.0 * 1024)));
            System.out.println();
            System.out.printf("OpenZL Compressed:   %s MB (%.2fx ratio, %.1f%% saved)%n",
                df2.format(totalOpenZL / (1024.0 * 1024)), openzlRatio, openzlSaved);
            System.out.printf("  └─ Total Time:     %s%n", formatDuration(totalOpenZLTime));
            System.out.printf("  └─ Total CPU:      %.2f seconds%n", totalOpenZLCPU);
            System.out.printf("  └─ Avg Memory:     %.1f MB%n", totalOpenZLMem / successCount);
            System.out.printf("  └─ Total IO:       %.1f MB%n", totalOpenZLIO);
            System.out.println();
            System.out.printf("Zstd Compressed:     %s MB (%.2fx ratio, %.1f%% saved)%n",
                df2.format(totalZstd / (1024.0 * 1024)), zstdRatio, zstdSaved);
            System.out.printf("  └─ Total Time:     %s%n", formatDuration(totalZstdTime));
            System.out.printf("  └─ Total CPU:      %.2f seconds%n", totalZstdCPU);
            System.out.printf("  └─ Avg Memory:     %.1f MB%n", totalZstdMem / successCount);
            System.out.printf("  └─ Total IO:       %.1f MB%n", totalZstdIO);
            System.out.println("=".repeat(120));
            
            // Final winner
            System.out.println();
            if (totalOpenZL < totalZstd) {
                double improvement = (1 - (double) totalOpenZL / totalZstd) * 100;
                System.out.printf("🏆 WINNER: OpenZL (%.2f%% smaller than Zstd)%n", improvement);
            } else {
                double improvement = (1 - (double) totalZstd / totalOpenZL) * 100;
                System.out.printf("🏆 WINNER: Zstd (%.2f%% smaller than OpenZL)%n", improvement);
            }
            
            if (totalOpenZLTime < totalZstdTime) {
                System.out.printf("⚡ OpenZL is %.1f%% faster%n", (1 - (double) totalOpenZLTime / totalZstdTime) * 100);
            } else {
                System.out.printf("⚡ Zstd is %.1f%% faster%n", (1 - (double) totalZstdTime / totalOpenZLTime) * 100);
            }
            
            System.out.println();
            System.out.println("Output Directories:");
            System.out.println("  OpenZL: " + Paths.get("output/openzl").toAbsolutePath());
            System.out.println("  Zstd:   " + Paths.get("output/zstd").toAbsolutePath());
        }
        
        private String formatDuration(long ms) {
            if (ms < 1000) return ms + " ms";
            if (ms < 60000) return String.format("%.2f s", ms / 1000.0);
            long minutes = ms / 60000;
            long seconds = (ms % 60000) / 1000;
            return String.format("%d m %d s", minutes, seconds);
        }
    }
    
    // ==================== Main Entry Point ====================
    
    public static void main(String[] args) {
        String inputDir = "input";
        String pattern = "lineitem_*";
        
        // Parse arguments
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--input", "-i" -> inputDir = args[++i];
                case "--pattern", "-p" -> pattern = args[++i];
                case "--help", "-h" -> {
                    printHelp();
                    return;
                }
            }
        }
        
        try {
            AdvancedCompressionBenchmark benchmark = new AdvancedCompressionBenchmark(inputDir, pattern);
            BenchmarkReport report = benchmark.run();
            report.printFullReport();
        } catch (Exception e) {
            logger.error("Benchmark failed", e);
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
    
    private static void printHelp() {
        System.out.println("Advanced Compression Benchmark");
        System.out.println("==============================");
        System.out.println();
        System.out.println("Usage:");
        System.out.println("  java -cp openzl-compressor.jar com.openzl.AdvancedCompressionBenchmark [options]");
        System.out.println();
        System.out.println("Options:");
        System.out.println("  -i, --input DIR      Input directory (default: input)");
        System.out.println("  -p, --pattern PAT    File pattern (default: lineitem_*)");
        System.out.println("  -h, --help           Show this help");
        System.out.println();
        System.out.println("Features:");
        System.out.println("  - Compares OpenZL vs Zstd compression");
        System.out.println("  - Tracks CPU usage, memory consumption, and IO operations");
        System.out.println("  - Groups results by file format (CSV, Parquet, Avro)");
        System.out.println("  - Detailed per-file and summary reports");
    }
}
