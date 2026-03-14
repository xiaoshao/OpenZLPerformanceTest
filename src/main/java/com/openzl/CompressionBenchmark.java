package com.openzl;

import com.openzl.compress.FallbackCompressor;
import com.openzl.compress.OpenZLCompressor;
import com.openzl.compress.ZstdCompressor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.*;
import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.*;

/**
 * Compression Benchmark - Compare OpenZL vs Zstd
 */
public class CompressionBenchmark {
    
    private static final Logger logger = LoggerFactory.getLogger(CompressionBenchmark.class);
    
    private final Path inputDir;
    private final Path openzlOutputDir;
    private final Path zstdOutputDir;
    private final String filePattern;
    private final int threadPoolSize;
    
    public CompressionBenchmark(String inputDir, String filePattern, int threads) {
        this.inputDir = Paths.get(inputDir).toAbsolutePath().normalize();
        this.openzlOutputDir = this.inputDir.getParent().resolve("output/openzl");
        this.zstdOutputDir = this.inputDir.getParent().resolve("output/zstd");
        this.filePattern = filePattern;
        this.threadPoolSize = threads;
        
        logger.info("Compression Benchmark initialized:");
        logger.info("  Input:  {}", this.inputDir);
        logger.info("  OpenZL: {}", this.openzlOutputDir);
        logger.info("  Zstd:   {}", this.zstdOutputDir);
        logger.info("  Pattern: {}", this.filePattern);
        logger.info("  Threads: {}", this.threadPoolSize);
    }
    
    /**
     * Run benchmark comparing both compressors
     */
    public BenchmarkResult run() throws IOException, OpenZLException {
        // Find all matching files
        List<Path> files = findFiles();
        if (files.isEmpty()) {
            logger.warn("No files found matching pattern '{}' in {}", filePattern, inputDir);
            return new BenchmarkResult(Collections.emptyList());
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
        
        return new BenchmarkResult(results);
    }
    
    /**
     * Benchmark a single file with both compressors
     */
    private FileBenchmarkResult benchmarkFile(Path inputFile) {
        String fileName = inputFile.getFileName().toString();
        logger.info("\n{'='.repeat(60)}");
        logger.info("Benchmarking: {}", fileName);
        
        long originalSize;
        try {
            originalSize = Files.size(inputFile);
        } catch (IOException e) {
            logger.error("Failed to get file size: {}", fileName);
            return new FileBenchmarkResult(fileName, originalSize = 0, null, null);
        }
        
        // Benchmark OpenZL
        CompressorResult openzlResult = runOpenZL(inputFile);
        
        // Benchmark Zstd
        CompressorResult zstdResult = runZstd(inputFile);
        
        return new FileBenchmarkResult(fileName, originalSize, openzlResult, zstdResult);
    }
    
    /**
     * Run OpenZL compression
     */
    private CompressorResult runOpenZL(Path inputFile) {
        String fileName = inputFile.getFileName().toString();
        Path outputFile = openzlOutputDir.resolve(fileName + ".ozl");
        
        long startTime = System.currentTimeMillis();
        
        try {
            // Try OpenZL native first
            try (OpenZLCompressor compressor = new OpenZLCompressor()) {
                var result = compressor.compressFile(inputFile, outputFile);
                long duration = System.currentTimeMillis() - startTime;
                
                return new CompressorResult(
                    "OpenZL (Native)",
                    true,
                    result.originalSize(),
                    result.compressedSize(),
                    result.compressionRatio(),
                    result.speedMBps(),
                    duration,
                    null
                );
            }
        } catch (UnsatisfiedLinkError | NoClassDefFoundError | Exception e) {
            // Fall back to Java Deflate
            logger.warn("OpenZL native failed, using fallback: {}", e.getMessage());
            
            try (FallbackCompressor compressor = new FallbackCompressor()) {
                var result = compressor.compressFile(inputFile, outputFile);
                long duration = System.currentTimeMillis() - startTime;
                
                return new CompressorResult(
                    "OpenZL (Fallback/Deflate)",
                    true,
                    result.originalSize(),
                    result.compressedSize(),
                    result.compressionRatio(),
                    result.speedMBps(),
                    duration,
                    null
                );
            } catch (Exception e2) {
                long duration = System.currentTimeMillis() - startTime;
                return new CompressorResult(
                    "OpenZL",
                    false,
                    0, 0, 0, 0, duration,
                    e2.getMessage()
                );
            }
        }
    }
    
    /**
     * Run Zstd compression
     */
    private CompressorResult runZstd(Path inputFile) {
        String fileName = inputFile.getFileName().toString();
        Path outputFile = zstdOutputDir.resolve(fileName + ".zst");
        
        long startTime = System.currentTimeMillis();
        
        try (ZstdCompressor compressor = new ZstdCompressor(3)) {
            var result = compressor.compressFile(inputFile, outputFile);
            long duration = System.currentTimeMillis() - startTime;
            
            return new CompressorResult(
                "Zstd (Level 3)",
                true,
                result.originalSize(),
                result.compressedSize(),
                result.compressionRatio(),
                result.speedMBps(),
                duration,
                null
            );
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startTime;
            return new CompressorResult(
                "Zstd",
                false,
                0, 0, 0, 0, duration,
                e.getMessage()
            );
        }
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
    
    /**
     * Benchmark results for all files
     */
    public record BenchmarkResult(List<FileBenchmarkResult> fileResults) {
        
        public void printSummary() {
            System.out.println("\n" + "=".repeat(100));
            System.out.println("                        COMPRESSION BENCHMARK RESULTS");
            System.out.println("=".repeat(100));
            
            // Print detailed results for each file
            for (FileBenchmarkResult result : fileResults) {
                result.printDetailed();
            }
            
            // Print overall summary
            System.out.println("\n" + "=".repeat(100));
            System.out.println("                             OVERALL SUMMARY");
            System.out.println("=".repeat(100));
            
            long totalOriginal = 0;
            long totalOpenZL = 0;
            long totalZstd = 0;
            int openzlSuccess = 0;
            int zstdSuccess = 0;
            
            double totalOpenZLSpeed = 0;
            double totalZstdSpeed = 0;
            int openzlSpeedCount = 0;
            int zstdSpeedCount = 0;
            
            for (FileBenchmarkResult r : fileResults) {
                totalOriginal += r.originalSize();
                
                if (r.openzlResult() != null && r.openzlResult().success()) {
                    totalOpenZL += r.openzlResult().compressedSize();
                    openzlSuccess++;
                    if (r.openzlResult().speedMBps() > 0) {
                        totalOpenZLSpeed += r.openzlResult().speedMBps();
                        openzlSpeedCount++;
                    }
                }
                
                if (r.zstdResult() != null && r.zstdResult().success()) {
                    totalZstd += r.zstdResult().compressedSize();
                    zstdSuccess++;
                    if (r.zstdResult().speedMBps() > 0) {
                        totalZstdSpeed += r.zstdResult().speedMBps();
                        zstdSpeedCount++;
                    }
                }
            }
            
            DecimalFormat df = new DecimalFormat("#,##0.00");
            DecimalFormat intf = new DecimalFormat("#,##0");
            
            System.out.printf("Files processed:        %d%n", fileResults.size());
            System.out.printf("OpenZL success:         %d/%d%n", openzlSuccess, fileResults.size());
            System.out.printf("Zstd success:           %d/%d%n", zstdSuccess, fileResults.size());
            System.out.println("-".repeat(100));
            System.out.printf("Total Original Size:    %15s bytes (%s MB)%n", 
                intf.format(totalOriginal), df.format(totalOriginal / 1024.0 / 1024.0));
            
            if (openzlSuccess > 0) {
                double openzlRatio = totalOriginal / (double) totalOpenZL;
                double openzlSaved = (1 - (double) totalOpenZL / totalOriginal) * 100;
                System.out.printf("Total OpenZL Size:      %15s bytes (%s MB)  Ratio: %6.2fx  Saved: %5.1f%%  Avg Speed: %6.2f MB/s%n",
                    intf.format(totalOpenZL), df.format(totalOpenZL / 1024.0 / 1024.0),
                    openzlRatio, openzlSaved,
                    openzlSpeedCount > 0 ? totalOpenZLSpeed / openzlSpeedCount : 0);
            }
            
            if (zstdSuccess > 0) {
                double zstdRatio = totalOriginal / (double) totalZstd;
                double zstdSaved = (1 - (double) totalZstd / totalOriginal) * 100;
                System.out.printf("Total Zstd Size:        %15s bytes (%s MB)  Ratio: %6.2fx  Saved: %5.1f%%  Avg Speed: %6.2f MB/s%n",
                    intf.format(totalZstd), df.format(totalZstd / 1024.0 / 1024.0),
                    zstdRatio, zstdSaved,
                    zstdSpeedCount > 0 ? totalZstdSpeed / zstdSpeedCount : 0);
            }
            
            if (openzlSuccess > 0 && zstdSuccess > 0) {
                System.out.println("-".repeat(100));
                if (totalOpenZL < totalZstd) {
                    double improvement = (1 - (double) totalOpenZL / totalZstd) * 100;
                    System.out.printf("Winner: OpenZL (%.1f%% smaller than Zstd)%n", improvement);
                } else if (totalZstd < totalOpenZL) {
                    double improvement = (1 - (double) totalZstd / totalOpenZL) * 100;
                    System.out.printf("Winner: Zstd (%.1f%% smaller than OpenZL)%n", improvement);
                } else {
                    System.out.println("Both compressors achieved same size");
                }
            }
            
            System.out.println("=".repeat(100));
            
            // Print output locations
            System.out.println("\nOutput Locations:");
            System.out.println("  OpenZL: " + Paths.get("output/openzl").toAbsolutePath());
            System.out.println("  Zstd:   " + Paths.get("output/zstd").toAbsolutePath());
        }
    }
    
    /**
     * Benchmark result for a single file
     */
    public record FileBenchmarkResult(
        String fileName,
        long originalSize,
        CompressorResult openzlResult,
        CompressorResult zstdResult
    ) {
        public void printDetailed() {
            DecimalFormat df = new DecimalFormat("#,##0.00");
            DecimalFormat intf = new DecimalFormat("#,##0");
            
            System.out.println("\n" + "-".repeat(100));
            System.out.printf("File: %s (%s MB)%n", fileName, df.format(originalSize / 1024.0 / 1024.0));
            System.out.println("-".repeat(100));
            System.out.printf("%-25s %12s %12s %10s %12s %10s %10s%n",
                "Compressor", "Size (bytes)", "Size (MB)", "Ratio", "Speed (MB/s)", "Time (ms)", "Status");
            System.out.println("-".repeat(100));
            
            if (openzlResult != null) {
                System.out.printf("%-25s %,12d %,12.2f %10.2fx %,12.2f %,10d %10s%n",
                    openzlResult.compressorName(),
                    openzlResult.compressedSize(),
                    openzlResult.compressedSize() / 1024.0 / 1024.0,
                    openzlResult.compressionRatio(),
                    openzlResult.speedMBps(),
                    openzlResult.durationMs(),
                    openzlResult.success() ? "✓" : "✗");
            }
            
            if (zstdResult != null) {
                System.out.printf("%-25s %,12d %,12.2f %10.2fx %,12.2f %,10d %10s%n",
                    zstdResult.compressorName(),
                    zstdResult.compressedSize(),
                    zstdResult.compressedSize() / 1024.0 / 1024.0,
                    zstdResult.compressionRatio(),
                    zstdResult.speedMBps(),
                    zstdResult.durationMs(),
                    zstdResult.success() ? "✓" : "✗");
            }
            
            // Show comparison
            if (openzlResult != null && openzlResult.success() && 
                zstdResult != null && zstdResult.success()) {
                System.out.println("-".repeat(100));
                if (openzlResult.compressedSize() < zstdResult.compressedSize()) {
                    double better = (1 - (double) openzlResult.compressedSize() / zstdResult.compressedSize()) * 100;
                    System.out.printf("OpenZL wins: %.2f%% smaller than Zstd%n", better);
                } else {
                    double better = (1 - (double) zstdResult.compressedSize() / openzlResult.compressedSize()) * 100;
                    System.out.printf("Zstd wins: %.2f%% smaller than OpenZL%n", better);
                }
            }
        }
    }
    
    /**
     * Result from a single compressor
     */
    public record CompressorResult(
        String compressorName,
        boolean success,
        long originalSize,
        long compressedSize,
        double compressionRatio,
        double speedMBps,
        long durationMs,
        String errorMessage
    ) {}
    
    /**
     * Main entry point for benchmark
     */
    public static void main(String[] args) {
        String inputDir = "input";
        String pattern = "lineitem_*";  // Default to lineitem files only
        int threads = Runtime.getRuntime().availableProcessors();
        
        // Parse arguments
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--input", "-i" -> inputDir = args[++i];
                case "--pattern", "-p" -> pattern = args[++i];
                case "--threads", "-t" -> threads = Integer.parseInt(args[++i]);
                case "--help", "-h" -> {
                    printHelp();
                    return;
                }
            }
        }
        
        try {
            CompressionBenchmark benchmark = new CompressionBenchmark(inputDir, pattern, threads);
            BenchmarkResult result = benchmark.run();
            result.printSummary();
        } catch (Exception e) {
            logger.error("Benchmark failed", e);
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        }
    }
    
    private static void printHelp() {
        System.out.println("Compression Benchmark - Compare OpenZL vs Zstd");
        System.out.println("=".repeat(60));
        System.out.println();
        System.out.println("Usage:");
        System.out.println("  java -cp openzl-compressor-1.0.0.jar com.openzl.CompressionBenchmark [options]");
        System.out.println();
        System.out.println("Options:");
        System.out.println("  -i, --input DIR      Input directory (default: input)");
        System.out.println("  -p, --pattern PAT    File pattern (default: lineitem_*)");
        System.out.println("  -t, --threads N      Number of threads (default: auto)");
        System.out.println("  -h, --help           Show this help");
        System.out.println();
        System.out.println("Examples:");
        System.out.println("  # Benchmark all lineitem files");
        System.out.println("  java -cp openzl-compressor-1.0.0.jar com.openzl.CompressionBenchmark");
        System.out.println();
        System.out.println("  # Benchmark specific size");
        System.out.println("  java -cp ... com.openzl.CompressionBenchmark --pattern 'lineitem_1g.*'");
        System.out.println();
        System.out.println("Output:");
        System.out.println("  OpenZL compressed files -> output/openzl/");
        System.out.println("  Zstd compressed files   -> output/zstd/");
    }
}
