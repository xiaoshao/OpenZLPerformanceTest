package com.openzl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

public class CompressorTest {
    
    @TempDir
    Path tempDir;
    
    @Test
    public void testAdaptiveCompressor() throws Exception {
        // Create test file
        Path inputFile = tempDir.resolve("test.txt");
        String content = "Hello, OpenZL! This is a test file for compression.\n".repeat(100);
        Files.writeString(inputFile, content);
        
        // Compress
        Path outputFile = tempDir.resolve("test.txt.ozl");
        try (AdaptiveCompressor compressor = new AdaptiveCompressor()) {
            var result = compressor.compressFile(inputFile, outputFile);
            
            assertNotNull(result);
            assertTrue(result.compressedSize() > 0);
            assertTrue(result.compressionRatio() > 0);
            
            System.out.println("Compression result: " + result);
        }
    }
    
    @Test
    public void testEmptyFile() throws Exception {
        Path inputFile = tempDir.resolve("empty.txt");
        Files.createFile(inputFile);
        
        try (AdaptiveCompressor compressor = new AdaptiveCompressor()) {
            byte[] compressed = compressor.compress(new byte[0]);
            assertEquals(0, compressed.length);
        }
    }
    
    @Test
    public void testLargeFile() throws Exception {
        // Create a larger test file
        Path inputFile = tempDir.resolve("large.bin");
        byte[] data = new byte[1024 * 1024]; // 1MB
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i % 256);
        }
        Files.write(inputFile, data);
        
        Path outputFile = tempDir.resolve("large.bin.ozl");
        try (AdaptiveCompressor compressor = new AdaptiveCompressor()) {
            var result = compressor.compressFile(inputFile, outputFile);
            
            assertNotNull(result);
            assertTrue(result.originalSize() == data.length);
            System.out.println("Large file compression: " + result);
        }
    }
}
