package com.openzl.compress;

import com.openzl.OpenZLException;
import com.openzl.OpenZLNative;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * OpenZL Compressor - Java wrapper for OpenZL compression
 */
public class OpenZLCompressor implements AutoCloseable {
    
    private static final Logger logger = LoggerFactory.getLogger(OpenZLCompressor.class);
    
    private final Pointer compressorCtx;
    private boolean closed = false;
    
    public OpenZLCompressor() throws OpenZLException {
        try {
            this.compressorCtx = OpenZLNative.INSTANCE.openzl_compressor_create();
            if (this.compressorCtx == null) {
                throw new OpenZLException("Failed to create OpenZL compressor context");
            }
            logger.info("OpenZL Compressor initialized, version: {}", 
                OpenZLNative.INSTANCE.openzl_version());
        } catch (UnsatisfiedLinkError e) {
            throw new OpenZLException("Failed to load OpenZL native library: " + e.getMessage() + 
                ". Make sure libopenzl is installed.");
        }
    }
    
    /**
     * Compress byte array
     * @param input input data
     * @return compressed data
     * @throws OpenZLException if compression fails
     */
    public byte[] compress(byte[] input) throws OpenZLException {
        checkClosed();
        
        if (input == null || input.length == 0) {
            return new byte[0];
        }
        
        long maxCompressedSize = OpenZLNative.INSTANCE.openzl_compress_bound(input.length);
        if (maxCompressedSize > Integer.MAX_VALUE) {
            throw new OpenZLException("Input too large for single compression buffer");
        }
        
        byte[] output = new byte[(int) maxCompressedSize];
        PointerByReference written = new PointerByReference();
        
        int result = OpenZLNative.INSTANCE.openzl_compress(
            compressorCtx,
            input,
            input.length,
            output,
            output.length,
            written
        );
        
        if (result != 0) {
            String errorMsg = OpenZLNative.INSTANCE.openzl_error_string(result);
            throw new OpenZLException(result, errorMsg);
        }
        
        long actualSize = Pointer.nativeValue(written.getValue());
        if (actualSize > Integer.MAX_VALUE) {
            throw new OpenZLException("Compressed size exceeds int limit");
        }
        
        // Trim to actual size
        byte[] compressed = new byte[(int) actualSize];
        System.arraycopy(output, 0, compressed, 0, (int) actualSize);
        
        logger.debug("Compressed {} bytes to {} bytes (ratio: {:.2f}x)",
            input.length, actualSize, (double) input.length / actualSize);
        
        return compressed;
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
        
        logger.info("Compressing file: {} -> {}", inputPath, outputPath);
        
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
        
        logger.info("Compression complete: {} -> {} bytes, ratio: {:.2f}x, speed: {:.2f} MB/s",
            originalSize, compressedSize, ratio, speedMBps);
        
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
        if (!closed && compressorCtx != null) {
            OpenZLNative.INSTANCE.openzl_compressor_destroy(compressorCtx);
            closed = true;
            logger.info("OpenZL Compressor closed");
        }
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
