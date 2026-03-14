# OpenZL Java Compressor - 使用指南

## 目录

1. [快速开始](#快速开始)
2. [项目结构](#项目结构)
3. [编译安装](#编译安装)
4. [使用方式](#使用方式)
5. [压缩对比测试](#压缩对比测试)
6. [生成PDF报告](#生成pdf报告)
7. [API使用](#api使用)
8. [常见问题](#常见问题)
9. [性能优化建议](#性能优化建议)

---

## 快速开始

### 1. 一键运行压缩对比

```bash
cd OpenZL-Java

# 编译项目
mvn clean package -DskipTests

# 运行完整对比测试（自动生成PDF报告）
java -jar target/openzl-compressor-1.0.0.jar --benchmark

# 生成PDF报告
python3 generate_report.py
```

---

## 项目结构

```
OpenZL-Java/
├── input/                          # 输入文件目录
│   ├── lineitem_100m.csv          # 100MB CSV测试数据
│   ├── lineitem_100m.parquet      # 100MB Parquet测试数据
│   ├── lineitem_100m.avro         # 100MB Avro测试数据
│   ├── lineitem_500m.*            # 500MB测试数据
│   └── lineitem_1g.*              # 1GB测试数据
├── output/                         # 输出目录
│   ├── openzl/                    # OpenZL压缩结果
│   └── zstd/                      # Zstd压缩结果
├── reports/                        # 生成的报告
│   └── compression_report_*.pdf   # PDF对比报告
├── src/
│   └── main/java/com/openzl/
│       ├── Main.java               # 主程序入口
│       ├── AdvancedCompressionBenchmark.java  # 高级对比测试
│       ├── compress/
│       │   ├── OpenZLCompressor.java
│       │   ├── ZstdCompressor.java
│       │   └── FallbackCompressor.java
│       └── util/
│           ├── SystemMonitor.java  # 系统资源监控
│           └── FileBatchProcessor.java
├── pom.xml                         # Maven配置
├── generate_report.py              # PDF报告生成脚本
└── README.md                       # 项目说明
```

---

## 编译安装

### 前置要求

- Java 17 或更高版本
- Maven 3.6+
- Python 3.8+ (用于生成PDF报告)

### 编译步骤

```bash
# 1. 进入项目目录
cd OpenZL-Java

# 2. 编译项目
mvn clean package -DskipTests

# 3. 验证编译结果
ls -lh target/openzl-compressor-1.0.0.jar
```

### 安装Python依赖（用于PDF生成）

```bash
# 创建虚拟环境
python3 -m venv venv

# 激活虚拟环境
source venv/bin/activate  # Linux/Mac
# 或
venv\Scripts\activate  # Windows

# 安装依赖
pip install reportlab matplotlib pandas
```

---

## 使用方式

### 1. 批量压缩（OpenZL）

```bash
# 压缩input/目录下所有文件到output/
java -jar target/openzl-compressor-1.0.0.jar

# 指定文件模式
java -jar target/openzl-compressor-1.0.0.jar --batch --pattern="*.csv"

# 使用多线程
java -jar target/openzl-compressor-1.0.0.jar --batch --threads=4
```

### 2. 单文件压缩

```bash
# 压缩单个文件
java -jar target/openzl-compressor-1.0.0.jar data.txt data.txt.ozl

# 自动命名输出
java -jar target/openzl-compressor-1.0.0.jar --single data.txt
```

### 3. 查看版本信息

```bash
java -jar target/openzl-compressor-1.0.0.jar --version
```

### 4. 查看帮助

```bash
java -jar target/openzl-compressor-1.0.0.jar --help
```

---

## 压缩对比测试

### 基础对比测试

```bash
# 运行OpenZL vs Zstd对比
java -jar target/openzl-compressor-1.0.0.jar --benchmark

# 只对比特定文件
java -jar target/openzl-compressor-1.0.0.jar --benchmark --pattern="lineitem_1g.csv"

# 对比特定格式
java -jar target/openzl-compressor-1.0.0.jar --benchmark --pattern="*.parquet"
```

### 高级对比测试（推荐）

使用 `AdvancedCompressionBenchmark` 类直接运行，获得更详细的资源监控：

```bash
# 完整对比测试
java -cp target/openzl-compressor-1.0.0.jar com.openzl.AdvancedCompressionBenchmark

# 指定输入目录和文件模式
java -cp target/openzl-compressor-1.0.0.jar com.openzl.AdvancedCompressionBenchmark \
    --input input \
    --pattern "lineitem_*"
```

### 对比指标说明

| 指标 | 说明 |
|------|------|
| Ratio | 压缩比 = 原始大小 / 压缩后大小 |
| Size | 压缩后文件大小 |
| Duration | 压缩耗时（毫秒） |
| Speed | 压缩速度（MB/s） |
| CPU Time | CPU时间（秒） |
| CPU Usage | CPU使用率（%） |
| Memory | 内存占用（MB） |
| IO Read/Write | IO读写量（MB） |

---

## 生成PDF报告

### 方法1：使用Python脚本（推荐）

#### 基础报告（压缩比、大小对比）
```bash
# 1. 先运行对比测试生成数据
java -jar target/openzl-compressor-1.0.0.jar --benchmark > benchmark_result.txt 2>&1

# 2. 生成PDF报告
python3 generate_report.py benchmark_result.txt

# 或生成带图表的完整报告
python3 generate_report.py --with-charts
```

#### 详细报告（包含CPU/内存/IO/时长）
```bash
# 生成包含所有指标的详细报告（柱状图包含原始、OpenZL、Zstd三组数据）
python3 generate_detailed_report.py

# 或使用日志文件
python3 generate_detailed_report.py benchmark_result.txt
```

**详细报告包含：**
- 三组柱状图对比：原始大小 vs OpenZL压缩后 vs Zstd压缩后
- 详细指标表格：压缩比、压缩时长、CPU时间、内存占用
- 按文件类型分组统计
- 横向PDF布局，适合打印

### 方法2：一键生成（自动化脚本）

```bash
# 运行完整测试并生成报告
./run_benchmark.sh
```

脚本内容：

```bash
#!/bin/bash
set -e

echo "=== OpenZL Compression Benchmark ==="
echo "Step 1: Running benchmark..."
java -jar target/openzl-compressor-1.0.0.jar --benchmark > benchmark.log 2>&1

echo "Step 2: Generating PDF report..."
python3 generate_report.py benchmark.log

echo "Step 3: Opening report..."
open reports/compression_report_*.pdf  # Mac
# xdg-open reports/compression_report_*.pdf  # Linux

echo "Done! Report saved to reports/"
```

### PDF报告类型

#### 1. 基础报告 (`generate_report.py`)
- **封面** - 测试概览和时间戳
- **执行摘要** - 关键指标汇总
- **可视化图表** - 压缩比、按类型汇总、空间节省饼图
- **详细结果** - 每个文件的基础对比（大小、压缩比）
- **结论建议** - 针对不同场景的推荐

#### 2. 详细报告 (`generate_detailed_report.py`) ⭐推荐
- **横向布局** - 更适合展示多列数据
- **三组柱状图** - Original vs OpenZL vs Zstd 大小对比
- **完整指标表格** - 包含：
  - 原始大小、OpenZL压缩大小、Zstd压缩大小
  - 压缩比（两组）
  - 压缩时长
  - CPU时间
  - 内存占用
- **按类型分组统计** - CSV/Parquet/Avro分别汇总
- **胜出者标识** - 每个文件和总体胜出者

### 报告对比

| 特性 | 基础报告 | 详细报告 |
|------|---------|---------|
| 页面方向 | 纵向 | 横向 |
| 柱状图 | 压缩比对比 | 原始+两组压缩大小对比 |
| 时长指标 | ❌ | ✅ |
| CPU指标 | ❌ | ✅ |
| 内存指标 | ❌ | ✅ |
| IO指标 | ❌ | ✅ |
| 适合场景 | 快速查看 | 深度分析 |

---

## API使用

### Java API示例

```java
import com.openzl.AdaptiveCompressor;
import com.openzl.compress.ZstdCompressor;
import com.openzl.AdvancedCompressionBenchmark;

// 1. 使用自适应压缩器（自动选择OpenZL或Fallback）
try (AdaptiveCompressor compressor = new AdaptiveCompressor()) {
    boolean isNative = compressor.isUsingOpenZL();
    System.out.println("Using native OpenZL: " + isNative);
    
    var result = compressor.compressFile(
        Path.of("input/data.csv"),
        Path.of("output/data.csv.ozl")
    );
    
    System.out.println("Compression ratio: " + result.compressionRatio());
    System.out.println("Speed: " + result.speedMBps() + " MB/s");
}

// 2. 使用Zstd压缩器
try (ZstdCompressor compressor = new ZstdCompressor(3)) {
    var result = compressor.compressFile(
        Path.of("input/data.csv"),
        Path.of("output/data.csv.zst")
    );
}

// 3. 运行完整对比测试
AdvancedCompressionBenchmark benchmark = new AdvancedCompressionBenchmark(
    "input", "lineitem_*"
);
AdvancedCompressionBenchmark.BenchmarkReport report = benchmark.run();
report.printFullReport();
```

### 系统资源监控

```java
import com.openzl.util.SystemMonitor;

try (SystemMonitor monitor = new SystemMonitor()) {
    monitor.start();
    
    // 执行压缩操作
    compressor.compressFile(input, output);
    
    SystemMonitor.ResourceMetrics metrics = monitor.stop();
    
    System.out.println("CPU Time: " + metrics.cpuTimeSeconds() + "s");
    System.out.println("Peak Memory: " + metrics.memoryMaxMB() + "MB");
    System.out.println("IO Total: " + metrics.ioTotalMB() + "MB");
}
```

---

## 常见问题

### Q1: OpenZL原生库加载失败？

```
[ERROR] Unable to load library 'openzl'
```

**解决方案**：

项目会自动降级到Java Deflate压缩。如需OpenZL原生压缩，请安装OpenZL库：

```bash
# macOS/Linux
git clone https://github.com/facebook/openzl.git
cd openzl
mkdir build && cd build
cmake ..
make && sudo make install

# 设置库路径
export OPENZL_LIB_PATH=/usr/local/lib
```

### Q2: PDF生成失败？

```bash
# 安装Python依赖
pip install reportlab matplotlib pandas

# 确保Python版本 >= 3.8
python3 --version
```

### Q3: 内存不足？

```bash
# 增加JVM内存
java -Xmx4g -jar target/openzl-compressor-1.0.0.jar --benchmark

# 或减少测试文件大小
java -jar target/openzl-compressor-1.0.0.jar --benchmark --pattern="lineitem_100m.*"
```

### Q4: 如何只测试特定格式？

```bash
# 只测试CSV文件
java -jar target/openzl-compressor-1.0.0.jar --benchmark --pattern="*.csv"

# 只测试Parquet文件
java -jar target/openzl-compressor-1.0.0.jar --benchmark --pattern="*.parquet"

# 只测试100MB文件
java -jar target/openzl-compressor-1.0.0.jar --benchmark --pattern="lineitem_100m.*"
```

---

## 性能优化建议

### 1. 选择合适的压缩算法

| 场景 | 推荐算法 | 原因 |
|------|---------|------|
| 结构化数据(CSV/Avro) | OpenZL | 压缩比高6-7% |
| 预压缩数据(Parquet) | Zstd | 速度快10-15倍，压缩比接近 |
| 速度优先 | Zstd | 速度快8-10倍 |
| 空间优先 | OpenZL | 压缩比更高 |

### 2. 批量处理优化

```bash
# 使用多线程处理多个文件
java -jar target/openzl-compressor-1.0.0.jar --batch --threads=4
```

### 3. 内存配置

```bash
# 对于大文件(1GB+)，建议增加堆内存
java -Xms2g -Xmx8g -jar target/openzl-compressor-1.0.0.jar --benchmark
```

### 4. 测试数据生成

```bash
# 生成自定义大小测试数据
cd OpenZL-Java
source venv/bin/activate
python3 generate_tpch_data.py
```

---

## 附录

### 测试数据规格

| 数据集 | 行数 | CSV大小 | Parquet大小 | Avro大小 |
|--------|------|---------|-------------|----------|
| lineitem_100m | ~900,000 | 106 MB | 31 MB | 103 MB |
| lineitem_500m | ~4,500,000 | 536 MB | 153 MB | 516 MB |
| lineitem_1g | ~9,000,000 | 1.1 GB | 314 MB | 1.0 GB |

### 联系与支持

- OpenZL官方: https://openzl.org/
- GitHub: https://github.com/facebook/openzl
- 项目Issues: 请在GitHub提交Issue

---

**最后更新**: 2024年3月
