#!/usr/bin/env python3
"""
Generate TPC-H lineitem table data in CSV, Parquet, and Avro formats.
Sizes: 100MB, 500MB, 1GB (target uncompressed CSV sizes)
"""

import os
import sys
import random
import string
from datetime import datetime, timedelta
from pathlib import Path
import pandas as pd
import numpy as np

# TPC-H lineitem schema
LINEITEM_COLUMNS = [
    'L_ORDERKEY', 'L_PARTKEY', 'L_SUPPKEY', 'L_LINENUMBER',
    'L_QUANTITY', 'L_EXTENDEDPRICE', 'L_DISCOUNT', 'L_TAX',
    'L_RETURNFLAG', 'L_LINESTATUS', 'L_SHIPDATE', 'L_COMMITDATE',
    'L_RECEIPTDATE', 'L_SHIPINSTRUCT', 'L_SHIPMODE', 'L_COMMENT'
]

SHIP_INSTRUCTIONS = [
    'DELIVER IN PERSON', 'COLLECT COD', 'NONE', 'TAKE BACK RETURN',
    'DELIVER IN PERSON', 'COLLECT COD'  # Weighted distribution
]

SHIP_MODES = ['REG AIR', 'AIR', 'RAIL', 'SHIP', 'TRUCK', 'MAIL', 'FOB']

RETURN_FLAGS = ['A', 'N', 'R']  # Approved, None, Rejected
LINE_STATUS = ['F', 'O']  # Fulfilled, Open


def random_date(start_date, end_date):
    """Generate random date between start and end."""
    time_between = end_date - start_date
    days_between = time_between.days
    random_days = random.randrange(days_between)
    return start_date + timedelta(days=random_days)


def generate_comment():
    """Generate random comment string (up to 44 chars)."""
    length = random.randint(10, 44)
    words = ['quickly', 'final', 'accounts', 'sleep', 'carefully', 'furious',
             'silent', 'pending', 'requests', 'packages', 'deposits',
             'slyly', 'even', 'ideas', 'detect', 'slyly', 'about', 'the',
             'blithely', 'regular', 'ironic', 'deposits', 'haggle', 'boldly']
    return ' '.join(random.choices(words, k=random.randint(3, 8)))[:length]


def generate_lineitem_batch(batch_size, start_key=1):
    """Generate a batch of lineitem records."""
    data = []
    base_date = datetime(1992, 1, 1)
    end_date = datetime(1998, 12, 31)
    
    for i in range(batch_size):
        orderkey = start_key + i
        partkey = random.randint(1, 200000)
        suppkey = random.randint(1, 10000)
        linenumber = random.randint(1, 7)
        quantity = round(random.uniform(1, 50), 2)
        extendedprice = round(quantity * random.uniform(100, 90000), 2)
        discount = round(random.uniform(0, 0.10), 2)
        tax = round(random.uniform(0, 0.08), 2)
        
        shipdate = random_date(base_date, end_date)
        commitdate = shipdate + timedelta(days=random.randint(30, 90))
        receiptdate = shipdate + timedelta(days=random.randint(1, 30))
        
        data.append({
            'L_ORDERKEY': orderkey,
            'L_PARTKEY': partkey,
            'L_SUPPKEY': suppkey,
            'L_LINENUMBER': linenumber,
            'L_QUANTITY': quantity,
            'L_EXTENDEDPRICE': extendedprice,
            'L_DISCOUNT': discount,
            'L_TAX': tax,
            'L_RETURNFLAG': random.choice(RETURN_FLAGS),
            'L_LINESTATUS': random.choice(LINE_STATUS),
            'L_SHIPDATE': shipdate.strftime('%Y-%m-%d'),
            'L_COMMITDATE': commitdate.strftime('%Y-%m-%d'),
            'L_RECEIPTDATE': receiptdate.strftime('%Y-%m-%d'),
            'L_SHIPINSTRUCT': random.choice(SHIP_INSTRUCTIONS),
            'L_SHIPMODE': random.choice(SHIP_MODES),
            'L_COMMENT': generate_comment()
        })
    
    return pd.DataFrame(data)


def estimate_rows_for_size(target_size_mb):
    """
    Estimate number of rows needed for target CSV size.
    Based on average lineitem row size (~120 bytes in CSV).
    """
    avg_row_size = 120  # bytes per row in CSV
    target_bytes = target_size_mb * 1024 * 1024
    return int(target_bytes / avg_row_size)


def generate_csv(df, output_path):
    """Save DataFrame to CSV."""
    output_path = Path(output_path)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    df.to_csv(output_path, index=False)
    size_mb = output_path.stat().st_size / (1024 * 1024)
    print(f"  CSV: {output_path} ({size_mb:.2f} MB)")
    return size_mb


def generate_parquet(df, output_path, compression='snappy'):
    """Save DataFrame to Parquet."""
    output_path = Path(output_path)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    df.to_parquet(output_path, index=False, compression=compression)
    size_mb = output_path.stat().st_size / (1024 * 1024)
    print(f"  Parquet ({compression}): {output_path} ({size_mb:.2f} MB)")
    return size_mb


def generate_avro(df, output_path):
    """Save DataFrame to Avro."""
    from fastavro import writer, parse_schema
    
    # Define Avro schema matching TPC-H lineitem
    schema = {
        'doc': 'TPC-H lineitem table',
        'name': 'LineItem',
        'namespace': 'tpch',
        'type': 'record',
        'fields': [
            {'name': 'L_ORDERKEY', 'type': 'long'},
            {'name': 'L_PARTKEY', 'type': 'long'},
            {'name': 'L_SUPPKEY', 'type': 'long'},
            {'name': 'L_LINENUMBER', 'type': 'int'},
            {'name': 'L_QUANTITY', 'type': 'double'},
            {'name': 'L_EXTENDEDPRICE', 'type': 'double'},
            {'name': 'L_DISCOUNT', 'type': 'double'},
            {'name': 'L_TAX', 'type': 'double'},
            {'name': 'L_RETURNFLAG', 'type': 'string'},
            {'name': 'L_LINESTATUS', 'type': 'string'},
            {'name': 'L_SHIPDATE', 'type': 'string'},
            {'name': 'L_COMMITDATE', 'type': 'string'},
            {'name': 'L_RECEIPTDATE', 'type': 'string'},
            {'name': 'L_SHIPINSTRUCT', 'type': 'string'},
            {'name': 'L_SHIPMODE', 'type': 'string'},
            {'name': 'L_COMMENT', 'type': 'string'},
        ]
    }
    
    parsed_schema = parse_schema(schema)
    
    # Convert DataFrame to records
    records = df.to_dict('records')
    
    output_path = Path(output_path)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    
    with open(output_path, 'wb') as out:
        writer(out, parsed_schema, records)
    
    size_mb = output_path.stat().st_size / (1024 * 1024)
    print(f"  Avro: {output_path} ({size_mb:.2f} MB)")
    return size_mb


def generate_dataset(target_size_mb, base_name, input_dir):
    """Generate a complete dataset in all formats."""
    print(f"\n{'='*60}")
    print(f"Generating {target_size_mb}MB dataset: {base_name}")
    print(f"{'='*60}")
    
    # Estimate rows needed
    estimated_rows = estimate_rows_for_size(target_size_mb)
    print(f"Estimated rows needed: {estimated_rows:,}")
    
    # Generate data in batches for memory efficiency
    batch_size = 100000
    total_batches = (estimated_rows + batch_size - 1) // batch_size
    
    all_dfs = []
    for batch_num in range(total_batches):
        current_batch_size = min(batch_size, estimated_rows - batch_num * batch_size)
        print(f"  Generating batch {batch_num + 1}/{total_batches} ({current_batch_size:,} rows)...")
        start_key = batch_num * batch_size + 1
        df = generate_lineitem_batch(current_batch_size, start_key)
        all_dfs.append(df)
    
    # Combine all batches
    print("  Combining batches...")
    df = pd.concat(all_dfs, ignore_index=True)
    print(f"  Total rows generated: {len(df):,}")
    
    # Generate CSV (baseline)
    csv_path = input_dir / f"{base_name}.csv"
    csv_size = generate_csv(df, csv_path)
    
    # Generate Parquet
    parquet_path = input_dir / f"{base_name}.parquet"
    parquet_size = generate_parquet(df, parquet_path)
    
    # Generate Avro
    avro_path = input_dir / f"{base_name}.avro"
    avro_size = generate_avro(df, avro_path)
    
    # Summary
    print(f"\n  Summary for {base_name}:")
    print(f"    CSV:     {csv_size:8.2f} MB")
    print(f"    Parquet: {parquet_size:8.2f} MB ({csv_size/parquet_size:.2f}x compression)")
    print(f"    Avro:    {avro_size:8.2f} MB ({csv_size/avro_size:.2f}x compression)")
    
    return {
        'csv_size': csv_size,
        'parquet_size': parquet_size,
        'avro_size': avro_size,
        'rows': len(df)
    }


def main():
    input_dir = Path('input')
    input_dir.mkdir(exist_ok=True)
    
    print("TPC-H Lineitem Data Generator")
    print("=" * 60)
    print(f"Output directory: {input_dir.absolute()}")
    
    # Target sizes
    targets = [
        (100, 'lineitem_100m'),
        (500, 'lineitem_500m'),
        (1000, 'lineitem_1g')
    ]
    
    results = {}
    for target_mb, name in targets:
        results[name] = generate_dataset(target_mb, name, input_dir)
    
    # Final summary
    print("\n" + "=" * 60)
    print("FINAL SUMMARY")
    print("=" * 60)
    print(f"{'Dataset':<20} {'CSV':>10} {'Parquet':>12} {'Avro':>12} {'Rows':>15}")
    print("-" * 60)
    for name, result in results.items():
        print(f"{name:<20} {result['csv_size']:>9.1f}MB {result['parquet_size']:>10.1f}MB "
              f"{result['avro_size']:>10.1f}MB {result['rows']:>15,}")
    
    print("\nFiles generated in:", input_dir.absolute())
    print("\nListing files:")
    for f in sorted(input_dir.iterdir()):
        if f.is_file():
            size_mb = f.stat().st_size / (1024 * 1024)
            print(f"  {f.name:<40} {size_mb:>10.2f} MB")


if __name__ == '__main__':
    main()
