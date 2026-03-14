package com.openzl.compress;

import com.openzl.OpenZLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Fallback compressor using Java's built-in Deflate (zlib) when OpenZL is not available.
 * This provides similar functionality with standard compression.
 */
public class FallbackCompressor implements AutoCloseable {
    
    private static final Logger logger = LoggerFactory.getLogger(FallbackCompressor.class);
    
    private final int compressionLevel;
    private boolean closed = false;
    
    public FallbackCompressor() {
        this(Deflater.DEFAULT_COMPRESSION);
    }
    
    public FallbackCompressor(int compressionLevel) {
        this.compressionLevel = compressionLevel;
        logger.warn("Using fallback compressor (Java Deflate). " +
            "Install OpenZL native library for better compression.");
    }
    
    /**
     * Compress byte array using Deflate
     */
    public byte[] compress(byte[] input) throws OpenZLException {
        checkClosed();
        
        if (input == null || input.length == 0) {
            return new byte[0];
        }
        
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             DeflaterOutputStream dos = new DeflaterOutputStream(baos, new Deflater(compressionLevel))) {
            
            dos.write(input);
            dos.finish();
            return baos.toByteArray();
            
        } catch (IOException e) {
            throw new OpenZLException("Compression failed: " + e.getMessage());
        }
    }
    
    /**
     * Compress a file
     */
    public CompressionResult compressFile(Path inputPath, Path outputPath) 
            throws IOException, OpenZLException {
        checkClosed();
        
        logger.info("Compressing file (fallback): {} -> {}", inputPath, outputPath);
        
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
        
        logger.info("Compression complete: {} -> {} bytes, ratio: {}x, speed: {} MB/s",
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
    
    private void checkClosed() throws OpenZLException {
        if (closed) {
            throw new OpenZLException("Compressor is closed");
        }
    }
    
    @Override
    public void close() {
        closed = true;
        logger.info("Fallback Compressor closed");
    }
    
    public record CompressionResult(
        String inputPath,
        String outputPath,
        long originalSize,
        long compressedSize,
        double compressionRatio,
        double speedMBps
    ) {}
}
