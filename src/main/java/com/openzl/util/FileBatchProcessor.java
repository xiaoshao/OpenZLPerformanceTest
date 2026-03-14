package com.openzl.util;

import com.openzl.OpenZLException;
import com.openzl.compress.OpenZLCompressor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/**
 * Batch file processor for OpenZL compression
 */
public class FileBatchProcessor {
    
    private static final Logger logger = LoggerFactory.getLogger(FileBatchProcessor.class);
    
    private final Path inputDir;
    private final Path outputDir;
    private final String filePattern;
    private final int threadPoolSize;
    
    public FileBatchProcessor(String inputDir, String outputDir) {
        this(inputDir, outputDir, "*", Runtime.getRuntime().availableProcessors());
    }
    
    public FileBatchProcessor(String inputDir, String outputDir, String filePattern) {
        this(inputDir, outputDir, filePattern, Runtime.getRuntime().availableProcessors());
    }
    
    public FileBatchProcessor(String inputDir, String outputDir, 
                              String filePattern, int threadPoolSize) {
        this.inputDir = Paths.get(inputDir).toAbsolutePath().normalize();
        this.outputDir = Paths.get(outputDir).toAbsolutePath().normalize();
        this.filePattern = filePattern;
        this.threadPoolSize = threadPoolSize;
        
        logger.info("FileBatchProcessor initialized:");
        logger.info("  Input directory: {}", this.inputDir);
        logger.info("  Output directory: {}", this.outputDir);
        logger.info("  File pattern: {}", this.filePattern);
        logger.info("  Thread pool size: {}", this.threadPoolSize);
    }
    
    /**
     * Process all matching files
     * @return list of processing results
     * @throws IOException if directory access fails
     * @throws OpenZLException if compression fails
     */
    public List<ProcessingResult> process() throws IOException, OpenZLException {
        // Create output directory if not exists
        Files.createDirectories(outputDir);
        
        // Find all matching files
        List<Path> filesToProcess = findFiles();
        
        if (filesToProcess.isEmpty()) {
            logger.warn("No files found matching pattern '{}' in {}", filePattern, inputDir);
            return List.of();
        }
        
        logger.info("Found {} files to process", filesToProcess.size());
        
        // Process files
        if (threadPoolSize > 1 && filesToProcess.size() > 1) {
            return processParallel(filesToProcess);
        } else {
            return processSequential(filesToProcess);
        }
    }
    
    /**
     * Find all files matching the pattern in input directory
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
        
        return files.stream()
            .sorted()
            .collect(Collectors.toList());
    }
    
    /**
     * Process files sequentially
     */
    private List<ProcessingResult> processSequential(List<Path> files) 
            throws IOException, OpenZLException {
        List<ProcessingResult> results = new ArrayList<>();
        
        try (OpenZLCompressor compressor = new OpenZLCompressor()) {
            for (Path file : files) {
                ProcessingResult result = processSingleFile(compressor, file);
                results.add(result);
            }
        }
        
        return results;
    }
    
    /**
     * Process files in parallel using thread pool
     */
    private List<ProcessingResult> processParallel(List<Path> files) 
            throws IOException, OpenZLException {
        ExecutorService executor = Executors.newFixedThreadPool(threadPoolSize);
        List<Future<ProcessingResult>> futures = new ArrayList<>();
        
        try {
            for (Path file : files) {
                Future<ProcessingResult> future = executor.submit(() -> {
                    // Each thread needs its own compressor instance
                    try (OpenZLCompressor compressor = new OpenZLCompressor()) {
                        return processSingleFile(compressor, file);
                    }
                });
                futures.add(future);
            }
            
            List<ProcessingResult> results = new ArrayList<>();
            for (Future<ProcessingResult> future : futures) {
                try {
                    results.add(future.get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new OpenZLException("Processing interrupted: " + e.getMessage());
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof IOException) {
                        throw (IOException) cause;
                    } else if (cause instanceof OpenZLException) {
                        throw (OpenZLException) cause;
                    } else {
                        throw new OpenZLException("Processing failed: " + cause.getMessage());
                    }
                }
            }
            
            return results;
        } finally {
            executor.shutdown();
        }
    }
    
    /**
     * Process a single file
     */
    private ProcessingResult processSingleFile(OpenZLCompressor compressor, Path inputFile) {
        String fileName = inputFile.getFileName().toString();
        Path outputFile = outputDir.resolve(fileName + ".ozl");
        
        long startTime = System.currentTimeMillis();
        
        try {
            var result = compressor.compressFile(inputFile, outputFile);
            long duration = System.currentTimeMillis() - startTime;
            
            return new ProcessingResult(
                fileName,
                true,
                result.originalSize(),
                result.compressedSize(),
                result.compressionRatio(),
                duration,
                null
            );
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startTime;
            logger.error("Failed to process file: {}", fileName, e);
            
            return new ProcessingResult(
                fileName,
                false,
                0,
                0,
                0.0,
                duration,
                e.getMessage()
            );
        }
    }
    
    /**
     * Print summary report
     */
    public void printSummary(List<ProcessingResult> results) {
        if (results.isEmpty()) {
            System.out.println("No files were processed.");
            return;
        }
        
        long totalOriginal = 0;
        long totalCompressed = 0;
        int successCount = 0;
        int failedCount = 0;
        
        for (ProcessingResult r : results) {
            if (r.success()) {
                totalOriginal += r.originalSize();
                totalCompressed += r.compressedSize();
                successCount++;
            } else {
                failedCount++;
            }
        }
        
        double overallRatio = totalCompressed > 0 ? 
            (double) totalOriginal / totalCompressed : 0.0;
        
        System.out.println("\n" + "=".repeat(60));
        System.out.println("           OpenZL Compression Summary");
        System.out.println("=".repeat(60));
        System.out.printf("Total files:      %d%n", results.size());
        System.out.printf("Successful:       %d%n", successCount);
        System.out.printf("Failed:           %d%n", failedCount);
        System.out.println("-".repeat(60));
        System.out.printf("Total original:   %s%n", formatSize(totalOriginal));
        System.out.printf("Total compressed: %s%n", formatSize(totalCompressed));
        System.out.printf("Space saved:      %s%n", formatSize(totalOriginal - totalCompressed));
        System.out.printf("Overall ratio:    %.2fx%n", overallRatio);
        System.out.println("=".repeat(60));
    }
    
    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.2f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format("%.2f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
    
    /**
     * Processing result for a single file
     */
    public record ProcessingResult(
        String fileName,
        boolean success,
        long originalSize,
        long compressedSize,
        double compressionRatio,
        long durationMs,
        String errorMessage
    ) {}
}
