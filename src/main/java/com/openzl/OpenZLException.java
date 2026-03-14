package com.openzl;

/**
 * OpenZL compression/decompression exception
 */
public class OpenZLException extends Exception {
    
    private final int errorCode;
    
    public OpenZLException(String message) {
        super(message);
        this.errorCode = -1;
    }
    
    public OpenZLException(int errorCode, String message) {
        super(String.format("OpenZL Error [%d]: %s", errorCode, message));
        this.errorCode = errorCode;
    }
    
    public int getErrorCode() {
        return errorCode;
    }
}
