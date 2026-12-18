#!/usr/bin/env python3
"""
PayLink NFR-2 Load Test Runner.
Target: 100 payments per second sustained for 60 seconds (6,000 payments) across
multiple customer accounts against the running Docker Compose stack.
"""

import argparse
import concurrent.futures
import json
import math
import random
import statistics
import time
import urllib.error
import urllib.request
import uuid


def http_json(url, method="GET", body=None, headers=None, timeout=15):
    req_headers = {"Content-Type": "application/json"}
    if headers:
        req_headers.update(headers)
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, headers=req_headers, method=method)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        raw = resp.read().decode("utf-8")
        return resp.status, json.loads(raw) if raw else {}


def provision_accounts(base_url, count, workers=20):
    accounts = []

    def create_one(idx):
        suffix = f"{idx % 10000:04d}{random.randint(1000, 9999)}"
        phone = f"015{suffix}"
        _, auth = http_json(
            f"{base_url}/api/v1/auth/register",
            method="POST",
            body={
                "fullName": f"Load User {idx}",
                "phone": phone,
                "email": None,
                "password": "LoadTestPassword@1",
            },
        )
        token = auth["token"]
        user_id = auth["user"]["userId"]
        http_json(
            f"{base_url}/api/v1/wallets/{user_id}/top-up",
            method="POST",
            headers={"Authorization": f"Bearer {token}"},
            body={
                "amount": 5000.00,
                "source": "SIMULATED_CARD",
                "externalReference": f"LOAD-TOPUP-{uuid.uuid4().hex}",
            },
        )
        return {"userId": user_id, "token": token, "phone": phone}

    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
        futures = [pool.submit(create_one, i) for i in range(count)]
        for fut in concurrent.futures.as_completed(futures):
            accounts.append(fut.result())
    return accounts


def execute_payment(base_url, account, idx):
    started = time.perf_counter()
    headers = {"Authorization": f"Bearer {account['token']}"}
    biller_choice = idx % 10
    if biller_choice < 6:
        inq_body = {
            "biller_code": "ELECTROCO",
            "service_code": "ELECTRICITY",
            "customer_reference": f"MTR-LT-{idx}",
            "inputs": {"meterNumber": f"MTR-LT-{idx}"},
        }
    elif biller_choice < 9:
        inq_body = {
            "biller_code": "AQUACO",
            "service_code": "WATER",
            "customer_reference": f"WTR-LT-{idx}",
            "inputs": {"accountNumber": f"WTR-LT-{idx}"},
        }
    else:
        inq_body = {
            "biller_code": "TOPUPNET",
            "service_code": "MOBILE",
            "customer_reference": account["phone"],
            "inputs": {"mobileNumber": account["phone"]},
            "requested_amount": 50.00,
        }

    _, quote = http_json(f"{base_url}/api/payments/inquiries", method="POST", body=inq_body, headers=headers)
    pay_headers = dict(headers)
    pay_headers["Idempotency-Key"] = f"lt-{uuid.uuid4().hex}"
    status, _ = http_json(
        f"{base_url}/api/payments",
        method="POST",
        headers=pay_headers,
        body={"inquiry_id": quote["inquiry_id"], "expected_total": quote["total_amount"]},
    )
    elapsed_ms = (time.perf_counter() - started) * 1000.0
    return status, elapsed_ms


def percentile(sorted_vals, pct):
    if not sorted_vals:
        return 0.0
    k = (len(sorted_vals) - 1) * (pct / 100.0)
    f = math.floor(k)
    c = math.ceil(k)
    if f == c:
        return sorted_vals[int(k)]
    return sorted_vals[f] * (c - k) + sorted_vals[c] * (k - f)


def main():
    parser = argparse.ArgumentParser(description="PayLink NFR-2 100 TPS Load Test")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--accounts", type=int, default=300)
    parser.add_argument("--target-tps", type=int, default=100)
    parser.add_argument("--duration-seconds", type=int, default=60)
    parser.add_argument("--workers", type=int, default=300)
    args = parser.parse_args()

    print(f"Provisioning {args.accounts} funded test accounts against {args.base_url}...")
    accounts = provision_accounts(args.base_url, args.accounts)
    total_requests = args.target_tps * args.duration_seconds
    print(f"Running load test: {args.target_tps} req/s for {args.duration_seconds}s ({total_requests} payments)...")

    latencies = []
    errors = 0
    start_time = time.perf_counter()

    with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as pool:
        futures = []
        for idx in range(total_requests):
            target_offset = idx / args.target_tps
            now_offset = time.perf_counter() - start_time
            if target_offset > now_offset:
                time.sleep(target_offset - now_offset)
            acc = accounts[idx % len(accounts)]
            futures.append(pool.submit(execute_payment, args.base_url, acc, idx))

        for fut in concurrent.futures.as_completed(futures):
            try:
                status, latency_ms = fut.result()
                latencies.append(latency_ms)
                if status >= 500:
                    errors += 1
            except Exception:
                errors += 1

    elapsed = time.perf_counter() - start_time
    latencies.sort()
    achieved_tps = len(latencies) / elapsed if elapsed > 0 else 0.0
    report = {
        "total_attempted": total_requests,
        "succeeded": len(latencies),
        "errors": errors,
        "elapsed_seconds": round(elapsed, 2),
        "achieved_tps": round(achieved_tps, 2),
        "p50_ms": round(percentile(latencies, 50), 2),
        "p95_ms": round(percentile(latencies, 95), 2),
        "p99_ms": round(percentile(latencies, 99), 2),
        "mean_ms": round(statistics.mean(latencies), 2) if latencies else 0.0,
    }
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
