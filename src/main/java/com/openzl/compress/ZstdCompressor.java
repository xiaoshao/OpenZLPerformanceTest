package com.openzl.compress;

import com.github.luben.zstd.Zstd;
import com.openzl.OpenZLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Zstd Compressor - Java wrapper using zstd-jni
 */
public class ZstdCompressor implements AutoCloseable {
    
    private static final Logger logger = LoggerFactory.getLogger(ZstdCompressor.class);
    
    private final int compressionLevel;
    private boolean closed = false;
    
    public ZstdCompressor() {
        this(3); // Default compression level
    }
    
    public ZstdCompressor(int compressionLevel) {
        this.compressionLevel = Math.max(1, Math.min(22, compressionLevel));
        logger.info("Zstd Compressor initialized (level: {})", this.compressionLevel);
    }
    
    /**
     * Compress byte array using Zstd
     * @param input input data
     * @return compressed data
     * @throws OpenZLException if compression fails
     */
    public byte[] compress(byte[] input) throws OpenZLException {
        checkClosed();
        
        if (input == null || input.length == 0) {
            return new byte[0];
        }
        
        try {
            return Zstd.compress(input, compressionLevel);
        } catch (Exception e) {
            throw new OpenZLException("Zstd compression failed: " + e.getMessage());
        }
    }
    
    /**
     * Compress a file
     * @param inputPath input file path
     * @param outputPath output file path
     * @return compression statistics
     * @throws IOException if file I/O fails
     * @throws OpenZLException if compression fails
     */
    public CompressionResult compressFile(Path inputPath, Path outputPath) 
            throws IOException, OpenZLException {
        checkClosed();
        
        logger.info("Compressing file with Zstd: {} -> {}", inputPath, outputPath);
        
        byte[] input = Files.readAllBytes(inputPath);
        long originalSize = input.length;
        
        long startTime = System.nanoTime();
        byte[] compressed = compress(input);
        long endTime = System.nanoTime();
        
        // Create output directory if needed
        Files.createDirectories(outputPath.getParent());
        Files.write(outputPath, compressed);
        
        long compressedSize = compressed.length;
        double ratio = originalSize / (double) compressedSize;
        double speedMBps = (originalSize / 1024.0 / 1024.0) / ((endTime - startTime) / 1e9);
        
        logger.info("Zstd compression complete: {} -> {} bytes, ratio: {}x, speed: {} MB/s",
            originalSize, compressedSize,
            String.format("%.2f", ratio),
            String.format("%.2f", speedMBps));
        
        return new CompressionResult(
            inputPath.toString(),
            outputPath.toString(),
            originalSize,
            compressedSize,
            ratio,
            speedMBps
        );
    }
    
    /**
     * Decompress byte array
     * @param compressed compressed data
     * @param originalSize original uncompressed size (must be known or stored)
     * @return decompressed data
     * @throws OpenZLException if decompression fails
     */
    public byte[] decompress(byte[] compressed, long originalSize) throws OpenZLException {
        checkClosed();
        
        if (compressed == null || compressed.length == 0) {
            return new byte[0];
        }
        
        try {
            return Zstd.decompress(compressed, (int) originalSize);
        } catch (Exception e) {
            throw new OpenZLException("Zstd decompression failed: " + e.getMessage());
        }
    }
    
    private void checkClosed() throws OpenZLException {
        if (closed) {
            throw new OpenZLException("Compressor is closed");
        }
    }
    
    @Override
    public void close() {
        closed = true;
        logger.info("Zstd Compressor closed");
    }
    
    /**
     * Get Zstd version
     */
    public static String getVersion() {
        return "1.5.5";
    }
    
    /**
     * Compression result statistics
     */
    public record CompressionResult(
        String inputPath,
        String outputPath,
        long originalSize,
        long compressedSize,
        double compressionRatio,
        double speedMBps
    ) {
        @Override
        public String toString() {
            return String.format(
                "CompressionResult{input='%s', output='%s', original=%d bytes, " +
                "compressed=%d bytes, ratio=%.2fx, speed=%.2f MB/s}",
                inputPath, outputPath, originalSize, compressedSize, 
                compressionRatio, speedMBps
            );
        }
    }
}
