package com.openzl;

import com.openzl.compress.FallbackCompressor;
import com.openzl.compress.OpenZLCompressor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

/**
 * Adaptive compressor that tries OpenZL first, falls back to Java Deflate if not available.
 * Provides a unified interface for both compressors.
 */
public class AdaptiveCompressor implements AutoCloseable {
    
    private static final Logger logger = LoggerFactory.getLogger(AdaptiveCompressor.class);
    
    private enum CompressorType {
        OPENZL, FALLBACK
    }
    
    private final CompressorType type;
    private final OpenZLCompressor openzlCompressor;
    private final FallbackCompressor fallbackCompressor;
    
    public AdaptiveCompressor() {
        OpenZLCompressor ozc = null;
        CompressorType detectedType;
        
        try {
            ozc = new OpenZLCompressor();
            detectedType = CompressorType.OPENZL;
            logger.info("Using OpenZL native compressor");
        } catch (OpenZLException | UnsatisfiedLinkError e) {
            detectedType = CompressorType.FALLBACK;
            logger.warn("OpenZL not available ({}), using fallback compressor", e.getMessage());
        }
        
        this.type = detectedType;
        this.openzlCompressor = ozc;
        this.fallbackCompressor = detectedType == CompressorType.FALLBACK 
            ? new FallbackCompressor() 
            : null;
    }
    
    /**
     * Check if OpenZL native library is being used
     */
    public boolean isUsingOpenZL() {
        return type == CompressorType.OPENZL;
    }
    
    /**
     * Compress byte array
     */
    public byte[] compress(byte[] input) throws OpenZLException {
        return switch (type) {
            case OPENZL -> openzlCompressor.compress(input);
            case FALLBACK -> fallbackCompressor.compress(input);
        };
    }
    
    /**
     * Compress a file
     */
    public CompressionResult compressFile(Path inputPath, Path outputPath) 
            throws IOException, OpenZLException {
        return switch (type) {
            case OPENZL -> {
                var result = openzlCompressor.compressFile(inputPath, outputPath);
                yield new CompressionResult(result.inputPath(), result.outputPath(),
                    result.originalSize(), result.compressedSize(),
                    result.compressionRatio(), result.speedMBps(), true);
            }
            case FALLBACK -> {
                var result = fallbackCompressor.compressFile(inputPath, outputPath);
                yield new CompressionResult(result.inputPath(), result.outputPath(),
                    result.originalSize(), result.compressedSize(),
                    result.compressionRatio(), result.speedMBps(), false);
            }
        };
    }
    
    /**
     * Compress with custom output path generator
     */
    public CompressionResult compressFile(Path inputPath, Path outputDir, String extension) 
            throws IOException, OpenZLException {
        String fileName = inputPath.getFileName().toString();
        Path outputPath = outputDir.resolve(fileName + extension);
        return compressFile(inputPath, outputPath);
    }
    
    @Override
    public void close() {
        if (openzlCompressor != null) {
            openzlCompressor.close();
        }
        if (fallbackCompressor != null) {
            fallbackCompressor.close();
        }
    }
    
    /**
     * Try to execute operation with fallback
     */
    public static <T> T tryWithFallback(
            Callable<T> openzlOperation, 
            Callable<T> fallbackOperation) throws Exception {
        try {
            return openzlOperation.call();
        } catch (OpenZLException | UnsatisfiedLinkError e) {
            logger.warn("OpenZL failed, trying fallback: {}", e.getMessage());
            return fallbackOperation.call();
        }
    }
    
    public record CompressionResult(
        String inputPath,
        String outputPath,
        long originalSize,
        long compressedSize,
        double compressionRatio,
        double speedMBps,
        boolean usedOpenZL
    ) {
        @Override
        public String toString() {
            return String.format(
                "CompressionResult{input='%s', output='%s', original=%d bytes, " +
                "compressed=%d bytes, ratio=%.2fx, speed=%.2f MB/s, native=%s}",
                inputPath, outputPath, originalSize, compressedSize, 
                compressionRatio, speedMBps, usedOpenZL
            );
        }
    }
}
