# OpenZL Java Compressor

Java 封装的 OpenZL 压缩工具，用于批量压缩文件。

## 项目结构

```
OpenZL-Java/
├── input/              # 输入文件目录
├── output/             # 压缩输出目录
├── native/             # 本地库文件
├── src/
│   └── main/
│       └── java/com/openzl/
│           ├── Main.java                    # 主程序入口
│           ├── OpenZLNative.java            # JNA 本地接口
│           ├── OpenZLException.java         # 异常类
│           ├── AdaptiveCompressor.java      # 自适应压缩器
│           ├── compress/
│           │   ├── OpenZLCompressor.java    # OpenZL 压缩器
│           │   ├── ZstdCompressor.java      # Zstd 压缩器
│           │   └── FallbackCompressor.java  # 备用压缩器 (Java Deflate)
│           ├── util/
│           │   ├── FileBatchProcessor.java  # 批量文件处理器
│           │   └── SystemMonitor.java       # 系统资源监控 (CPU/内存/IO)
│           ├── CompressionBenchmark.java    # 基础对比测试
│           └── AdvancedCompressionBenchmark.java  # 高级对比测试（含资源监控）
└── pom.xml
```

## 编译

```bash
cd OpenZL-Java
mvn clean package
```

## 使用方法

### 1. 批量压缩（默认）

将文件放入 `input/` 目录，运行：

```bash
java -jar target/openzl-compressor-1.0.0.jar
```

压缩结果将输出到 `output/` 目录。

### 2. 单文件压缩

```bash
java -jar target/openzl-compressor-1.0.0.jar data.txt data.txt.ozl
```

### 3. 批量压缩（带参数）

```bash
# 只压缩 .txt 文件
java -jar target/openzl-compressor-1.0.0.jar --batch --pattern="*.txt"

# 使用 4 个线程并行压缩
java -jar target/openzl-compressor-1.0.0.jar --batch --threads=4
```

### 4. 压缩算法对比 (OpenZL vs Zstd)

```bash
# 对比压缩所有文件
# OpenZL 输出到 output/openzl/，Zstd 输出到 output/zstd/
java -jar target/openzl-compressor-1.0.0.jar --benchmark

# 只对比特定文件
java -jar target/openzl-compressor-1.0.0.jar --benchmark --pattern="lineitem_1g.csv"

# 对比特定格式
java -jar target/openzl-compressor-1.0.0.jar --benchmark --pattern="*.csv"
```

## OpenZL 本地库安装

### macOS

```bash
# 从源码编译安装 OpenZL
git clone https://github.com/facebook/openzl.git
cd openzl
mkdir build && cd build
cmake ..
make
sudo make install
```

### Linux

```bash
# Ubuntu/Debian
sudo apt-get install build-essential cmake

# 编译安装 OpenZL
git clone https://github.com/facebook/openzl.git
cd openzl
mkdir build && cd build
cmake ..
make -j$(nproc)
sudo make install
sudo ldconfig
```

### 指定本地库路径

如果 OpenZL 安装在非标准路径：

```bash
export OPENZL_LIB_PATH=/path/to/openzl/lib
java -jar target/openzl-compressor-1.0.0.jar
```

## 特性

- ✅ **OpenZL 原生压缩** - 利用 Meta 的高效结构化数据压缩算法
- ✅ **Zstd 压缩** - 集成 Facebook Zstd 压缩算法
- ✅ **高级对比测试** - 详细的 OpenZL vs Zstd 对比报告
  - CPU 时间和使用率
  - 内存占用（峰值/平均）
  - IO 吞吐量（读/写）
  - 压缩时长和速度
  - 按文件格式分组统计
- ✅ **自动降级** - OpenZL 不可用时自动使用 Java Deflate (zlib)
- ✅ **批量处理** - 支持多线程并行压缩
- ✅ **文件过滤** - 支持通配符模式匹配文件
- ✅ **详细统计** - 压缩比、速度、节省空间等统计信息

## 注意事项

1. **结构化数据优势**: OpenZL 对结构化数据（CSV、Parquet、数据库表、日志等）压缩效果最佳
2. **纯文本**: 对于纯文本文件，OpenZL 会自动降级到 zstd 级别
3. **库依赖**: 需要安装 OpenZL C 库才能获得最佳性能

## API 使用示例

```java
import com.openzl.AdaptiveCompressor;

// 使用自适应压缩器（自动选择 OpenZL 或 Fallback）
try (AdaptiveCompressor compressor = new AdaptiveCompressor()) {
    // 检查是否使用了 OpenZL
    boolean usingOpenZL = compressor.isUsingOpenZL();
    
    // 压缩文件
    var result = compressor.compressFile(
        Path.of("input/data.csv"), 
        Path.of("output/data.csv.ozl")
    );
    
    System.out.println("压缩比: " + result.compressionRatio());
    System.out.println("速度: " + result.speedMBps() + " MB/s");
}
```

## 许可证

MIT License
