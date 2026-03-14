package com.openzl.util;

import com.sun.management.OperatingSystemMXBean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * System resource monitor for tracking CPU, Memory, and IO during compression
 */
public class SystemMonitor implements AutoCloseable {
    
    private static final Logger logger = LoggerFactory.getLogger(SystemMonitor.class);
    
    private final OperatingSystemMXBean osBean;
    private final MemoryMXBean memoryBean;
    private final ScheduledExecutorService executor;
    private final AtomicBoolean running;
    
    // CPU metrics
    private final AtomicLong cpuTimeStart;
    private volatile double cpuBaseline;
    
    // Memory metrics
    private volatile long memoryUsedStart;
    private volatile long memoryUsedMax;
    private volatile long memoryUsedAvg;
    private long memorySamples;
    
    // IO metrics (for current process)
    private volatile long bytesReadStart;
    private volatile long bytesWrittenStart;
    private volatile long diskReadStart;
    private volatile long diskWriteStart;
    
    // Sampling
    private ScheduledFuture<?> samplingTask;
    
    public SystemMonitor() {
        this.osBean = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        this.memoryBean = ManagementFactory.getMemoryMXBean();
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SystemMonitor");
            t.setDaemon(true);
            return t;
        });
        this.running = new AtomicBoolean(false);
        
        this.cpuTimeStart = new AtomicLong(0);
        this.memoryUsedMax = 0;
        this.memoryUsedAvg = 0;
        this.memorySamples = 0;
    }
    
    /**
     * Start monitoring system resources
     */
    public void start() {
        if (running.compareAndSet(false, true)) {
            // Record baseline
            cpuBaseline = osBean.getProcessCpuLoad();
            memoryUsedStart = getUsedMemory();
            memoryUsedMax = memoryUsedStart;
            memoryUsedAvg = memoryUsedStart;
            memorySamples = 1;
            
            // Try to get IO stats (platform dependent)
            bytesReadStart = getProcessBytesRead();
            bytesWrittenStart = getProcessBytesWritten();
            
            cpuTimeStart.set(osBean.getProcessCpuTime());
            
            // Start sampling task (every 100ms)
            samplingTask = executor.scheduleAtFixedRate(this::sample, 100, 100, TimeUnit.MILLISECONDS);
            
            logger.debug("System monitoring started");
        }
    }
    
    /**
     * Stop monitoring and return metrics
     */
    public ResourceMetrics stop() {
        if (running.compareAndSet(true, false)) {
            if (samplingTask != null) {
                samplingTask.cancel(false);
            }
            
            // Final sample
            sample();
            
            long cpuTimeEnd = osBean.getProcessCpuTime();
            long cpuTimeUsed = cpuTimeEnd - cpuTimeStart.get();
            
            long bytesReadEnd = getProcessBytesRead();
            long bytesWrittenEnd = getProcessBytesWritten();
            
            long currentMemory = getUsedMemory();
            memoryUsedMax = Math.max(memoryUsedMax, currentMemory);
            
            ResourceMetrics metrics = new ResourceMetrics(
                // CPU
                cpuTimeUsed / 1_000_000_000.0, // Convert to seconds
                getProcessCpuUsage(),
                
                // Memory
                memoryUsedStart / (1024.0 * 1024),
                memoryUsedMax / (1024.0 * 1024),
                memoryUsedAvg / (1024.0 * 1024),
                
                // IO
                (bytesReadEnd - bytesReadStart) / (1024.0 * 1024),
                (bytesWrittenEnd - bytesWrittenStart) / (1024.0 * 1024),
                (bytesReadEnd - bytesReadStart + bytesWrittenEnd - bytesWrittenStart) / (1024.0 * 1024)
            );
            
            logger.debug("System monitoring stopped: {}", metrics);
            return metrics;
        }
        return ResourceMetrics.empty();
    }
    
    /**
     * Sample current resource usage
     */
    private void sample() {
        try {
            long currentMemory = getUsedMemory();
            memoryUsedMax = Math.max(memoryUsedMax, currentMemory);
            memoryUsedAvg = (memoryUsedAvg * memorySamples + currentMemory) / (memorySamples + 1);
            memorySamples++;
        } catch (Exception e) {
            logger.warn("Failed to sample metrics: {}", e.getMessage());
        }
    }
    
    /**
     * Get current process CPU usage (0-100%)
     */
    public double getProcessCpuUsage() {
        double load = osBean.getProcessCpuLoad();
        return load >= 0 ? load * 100 : -1;
    }
    
    /**
     * Get current system CPU usage (0-100%)
     */
    public double getSystemCpuUsage() {
        double load = osBean.getSystemCpuLoad();
        return load >= 0 ? load * 100 : -1;
    }
    
    /**
     * Get used heap memory in bytes
     */
    private long getUsedMemory() {
        MemoryUsage heapUsage = memoryBean.getHeapMemoryUsage();
        MemoryUsage nonHeapUsage = memoryBean.getNonHeapMemoryUsage();
        return heapUsage.getUsed() + nonHeapUsage.getUsed();
    }
    
    /**
     * Try to get process bytes read (platform dependent)
     */
    private long getProcessBytesRead() {
        try {
            // Try to get from /proc on Linux
            Path ioFile = Paths.get("/proc/self/io");
            if (Files.exists(ioFile)) {
                for (String line : Files.readAllLines(ioFile)) {
                    if (line.startsWith("read_bytes:")) {
                        return Long.parseLong(line.split("\\s+")[1]);
                    }
                }
            }
        } catch (Exception e) {
            // Ignore
        }
        return 0;
    }
    
    /**
     * Try to get process bytes written (platform dependent)
     */
    private long getProcessBytesWritten() {
        try {
            // Try to get from /proc on Linux
            Path ioFile = Paths.get("/proc/self/io");
            if (Files.exists(ioFile)) {
                for (String line : Files.readAllLines(ioFile)) {
                    if (line.startsWith("write_bytes:")) {
                        return Long.parseLong(line.split("\\s+")[1]);
                    }
                }
            }
        } catch (Exception e) {
            // Ignore
        }
        return 0;
    }
    
    /**
     * Get system memory info
     */
    public MemoryInfo getSystemMemoryInfo() {
        long total = osBean.getTotalPhysicalMemorySize();
        long free = osBean.getFreePhysicalMemorySize();
        return new MemoryInfo(
            total / (1024.0 * 1024 * 1024),
            (total - free) / (1024.0 * 1024 * 1024),
            free / (1024.0 * 1024 * 1024),
            ((total - free) * 100.0) / total
        );
    }
    
    @Override
    public void close() {
        stop();
        executor.shutdown();
    }
    
    /**
     * Resource usage metrics
     */
    public record ResourceMetrics(
        double cpuTimeSeconds,      // Total CPU time used
        double cpuUsagePercent,     // Average CPU usage percentage
        double memoryStartMB,       // Memory at start
        double memoryMaxMB,         // Peak memory usage
        double memoryAvgMB,         // Average memory usage
        double ioReadMB,            // MB read from disk
        double ioWriteMB,           // MB written to disk
        double ioTotalMB            // Total IO (read + write)
    ) {
        public static ResourceMetrics empty() {
            return new ResourceMetrics(0, 0, 0, 0, 0, 0, 0, 0);
        }
        
        @Override
        public String toString() {
            return String.format(
                "ResourceMetrics{cpu=%.2fs @ %.1f%%, memory=[%.1f→%.1f→avg:%.1f]MB, io=[R:%.1f/W:%.1f/T:%.1f]MB}",
                cpuTimeSeconds, cpuUsagePercent,
                memoryStartMB, memoryMaxMB, memoryAvgMB,
                ioReadMB, ioWriteMB, ioTotalMB
            );
        }
    }
    
    /**
     * System memory information
     */
    public record MemoryInfo(
        double totalGB,
        double usedGB,
        double freeGB,
        double usagePercent
    ) {
        @Override
        public String toString() {
            return String.format("%.2fGB / %.2fGB (%.1f%%)", usedGB, totalGB, usagePercent);
        }
    }
}
