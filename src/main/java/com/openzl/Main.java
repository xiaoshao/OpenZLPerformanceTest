package com.openzl;

import com.openzl.compress.OpenZLCompressor;
import com.openzl.util.FileBatchProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * OpenZL Java Compressor - Main Entry Point
 * 
 * Usage:
 *   java -jar openzl-compressor.jar <input_file> [output_file]
 *   java -jar openzl-compressor.jar --batch [--pattern="*"] [--threads=N]
 * 
 * Environment Variables:
 *   OPENZL_LIB_PATH - Path to libopenzl shared library (e.g., /usr/local/lib)
 */
public class Main {
    
    private static final Logger logger = LoggerFactory.getLogger(Main.class);
    
    private static final String DEFAULT_INPUT_DIR = "input";
    private static final String DEFAULT_OUTPUT_DIR = "output";
    private static final String DEFAULT_PATTERN = "*";
    
    public static void main(String[] args) {
        // Set library path from environment variable if provided
        String libPath = System.getenv("OPENZL_LIB_PATH");
        if (libPath != null) {
            System.setProperty("jna.library.path", libPath);
            logger.info("Using OpenZL library path: {}", libPath);
        }
        
        try {
            if (args.length == 0) {
                // Default: batch process input/ -> output/
                runBatchMode(DEFAULT_PATTERN, 0);
            } else if (args[0].equals("--help") || args[0].equals("-h")) {
                printHelp();
            } else if (args[0].equals("--version") || args[0].equals("-v")) {
                printVersion();
            } else if (args[0].equals("--benchmark")) {
                // Run advanced benchmark comparing OpenZL vs Zstd
                String pattern = "lineitem_*";
                
                for (int i = 1; i < args.length; i++) {
                    if (args[i].startsWith("--pattern=")) {
                        pattern = args[i].substring(10);
                    }
                }
                
                runAdvancedBenchmark(pattern);
            } else if (args[0].equals("--batch") || args[0].equals("-b")) {
                String pattern = DEFAULT_PATTERN;
                int threads = 0; // 0 means auto-detect
                
                for (int i = 1; i < args.length; i++) {
                    if (args[i].startsWith("--pattern=")) {
                        pattern = args[i].substring(10);
                    } else if (args[i].startsWith("--threads=")) {
                        threads = Integer.parseInt(args[i].substring(10));
                    }
                }
                
                runBatchMode(pattern, threads);
            } else if (args[0].equals("--single") || args[0].equals("-s")) {
                if (args.length < 2) {
                    System.err.println("Error: Missing input file path");
                    printHelp();
                    System.exit(1);
                }
                String inputFile = args[1];
                String outputFile = args.length > 2 ? args[2] : inputFile + ".ozl";
                runSingleFile(inputFile, outputFile);
            } else {
                // Single file mode: input output
                String inputFile = args[0];
                String outputFile = args.length > 1 ? args[1] : inputFile + ".ozl";
                runSingleFile(inputFile, outputFile);
            }
        } catch (Exception e) {
            logger.error("Error: {}", e.getMessage(), e);
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        }
    }
    
    /**
     * Run batch compression mode
     */
    private static void runBatchMode(String pattern, int threads) 
            throws IOException, OpenZLException {
        System.out.println("OpenZL Batch Compression");
        System.out.println("=======================");
        System.out.println("Input directory:  " + Paths.get(DEFAULT_INPUT_DIR).toAbsolutePath());
        System.out.println("Output directory: " + Paths.get(DEFAULT_OUTPUT_DIR).toAbsolutePath());
        System.out.println("File pattern:     " + pattern);
        System.out.println();
        
        FileBatchProcessor processor = threads > 0 
            ? new FileBatchProcessor(DEFAULT_INPUT_DIR, DEFAULT_OUTPUT_DIR, pattern, threads)
            : new FileBatchProcessor(DEFAULT_INPUT_DIR, DEFAULT_OUTPUT_DIR, pattern);
        
        List<FileBatchProcessor.ProcessingResult> results = processor.process();
        processor.printSummary(results);
        
        // Exit with error code if any files failed
        boolean hasFailures = results.stream().anyMatch(r -> !r.success());
        if (hasFailures) {
            System.exit(2);
        }
    }
    
    /**
     * Run single file compression
     */
    private static void runSingleFile(String inputPath, String outputPath) 
            throws IOException, OpenZLException {
        Path input = Paths.get(inputPath);
        Path output = Paths.get(outputPath);
        
        if (!Files.exists(input)) {
            throw new IOException("Input file does not exist: " + inputPath);
        }
        
        System.out.println("OpenZL Single File Compression");
        System.out.println("=============================");
        System.out.println("Input:  " + input.toAbsolutePath());
        System.out.println("Output: " + output.toAbsolutePath());
        System.out.println();
        
        try (OpenZLCompressor compressor = new OpenZLCompressor()) {
            var result = compressor.compressFile(input, output);
            
            System.out.println("Compression successful!");
            System.out.printf("Original size:   %d bytes%n", result.originalSize());
            System.out.printf("Compressed size: %d bytes%n", result.compressedSize());
            System.out.printf("Compression ratio: %.2fx%n", result.compressionRatio());
            System.out.printf("Speed: %.2f MB/s%n", result.speedMBps());
        }
    }
    
    /**
     * Run advanced benchmark comparing OpenZL vs Zstd with resource monitoring
     */
    private static void runAdvancedBenchmark(String pattern) throws Exception {
        AdvancedCompressionBenchmark benchmark = new AdvancedCompressionBenchmark(DEFAULT_INPUT_DIR, pattern);
        AdvancedCompressionBenchmark.BenchmarkReport report = benchmark.run();
        report.printFullReport();
    }
    
    /**
     * Print version information
     */
    private static void printVersion() {
        System.out.println("OpenZL Java Compressor v1.0.0");
        System.out.println("A Java wrapper for Meta's OpenZL compression library");
        
        try {
            String version = OpenZLNative.INSTANCE.openzl_version();
            System.out.println("Native library version: " + version);
        } catch (UnsatisfiedLinkError e) {
            System.out.println("Native library: Not loaded (" + e.getMessage() + ")");
        }
    }
    
    /**
     * Print help information
     */
    private static void printHelp() {
        System.out.println("OpenZL Java Compressor");
        System.out.println("======================");
        System.out.println();
        System.out.println("Usage:");
        System.out.println("  java -jar openzl-compressor.jar [command] [options] [input] [output]");
        System.out.println();
        System.out.println("Commands:");
        System.out.println("  (none)               Default batch compression with OpenZL");
        System.out.println("  -b, --batch          Batch mode (process input/ -> output/)");
        System.out.println("  -s, --single         Single file mode");
        System.out.println("  --benchmark          Compare OpenZL vs Zstd compression");
        System.out.println();
        System.out.println("Options:");
        System.out.println("  -h, --help           Show this help message");
        System.out.println("  -v, --version        Show version information");
        System.out.println("  --pattern=PATTERN    File pattern for batch mode (default: *)");
        System.out.println("  --threads=N          Number of threads for batch mode (default: auto)");
        System.out.println();
        System.out.println("Examples:");
        System.out.println("  # Batch process all files in input/ to output/");
        System.out.println("  java -jar openzl-compressor.jar");
        System.out.println("  java -jar openzl-compressor.jar --batch");
        System.out.println();
        System.out.println("  # Batch process with pattern");
        System.out.println("  java -jar openzl-compressor.jar --batch --pattern=\"*.txt\"");
        System.out.println();
        System.out.println("  # Compress single file");
        System.out.println("  java -jar openzl-compressor.jar data.txt data.txt.ozl");
        System.out.println("  java -jar openzl-compressor.jar --single data.txt");
        System.out.println();
        System.out.println("  # Benchmark: Compare OpenZL vs Zstd (with CPU/Memory/IO metrics)");
        System.out.println("  java -jar openzl-compressor.jar --benchmark");
        System.out.println("  java -jar openzl-compressor.jar --benchmark --pattern='lineitem_1g.*'");
        System.out.println();
        System.out.println("  Metrics tracked:");
        System.out.println("    - Compression ratio and speed");
        System.out.println("    - CPU time and usage percentage");
        System.out.println("    - Memory consumption (peak/avg)");
        System.out.println("    - IO operations (read/write MB)");
        System.out.println("    - Results grouped by file format");
        System.out.println();
        System.out.println("Environment Variables:");
        System.out.println("  OPENZL_LIB_PATH      Path to libopenzl.so/dylib/dll");
        System.out.println();
        System.out.println("Note:");
        System.out.println("  Ensure libopenzl is installed and accessible.");
        System.out.println("  Visit https://openzl.org/ for installation instructions.");
    }
}
