package com.openzl;

import com.sun.jna.*;
import com.sun.jna.ptr.PointerByReference;

/**
 * JNA interface for OpenZL native library
 */
public interface OpenZLNative extends Library {
    
    // Try to load the native library
    OpenZLNative INSTANCE = Native.load("openzl", OpenZLNative.class);
    
    /**
     * Get OpenZL version
     */
    String openzl_version();
    
    /**
     * Create a new compressor context
     * @return context pointer
     */
    Pointer openzl_compressor_create();
    
    /**
     * Destroy compressor context
     * @param ctx context pointer
     */
    void openzl_compressor_destroy(Pointer ctx);
    
    /**
     * Compress data
     * @param ctx compressor context
     * @param input input buffer
     * @param inputSize input size
     * @param output output buffer
     * @param outputSize output buffer size
     * @param outputWritten actual written size (out parameter)
     * @return 0 on success, error code otherwise
     */
    int openzl_compress(Pointer ctx, 
                        byte[] input, 
                        long inputSize,
                        byte[] output, 
                        long outputSize,
                        PointerByReference outputWritten);
    
    /**
     * Get error string from error code
     * @param errorCode error code
     * @return error message
     */
    String openzl_error_string(int errorCode);
    
    /**
     * Get maximum compressed size
     * @param uncompressedSize original size
     * @return maximum compressed size
     */
    long openzl_compress_bound(long uncompressedSize);
}
