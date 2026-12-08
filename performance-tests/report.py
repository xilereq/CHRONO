import csv
import glob
import json
import os
import sys


def parse_k6_json(filepath):
    with open(filepath, "r", encoding="utf-8") as f:
        data = json.load(f)

    metrics = data.get("metrics", {})
    reqs = metrics.get("http_reqs", {})
    dur = metrics.get("http_req_duration", {})
    failed = metrics.get("http_req_failed", {})

    count = int(reqs.get("count", 0))
    rps = float(reqs.get("rate", 0.0))

    avg_ms = float(dur.get("avg", 0.0))
    med_ms = float(dur.get("med", 0.0))
    p90_ms = float(dur.get("p(90)", 0.0))
    p95_ms = float(dur.get("p(95)", 0.0))
    max_ms = float(dur.get("max", 0.0))

    if "value" in failed:
        err_rate = float(failed["value"]) * 100.0
    else:
        passes = float(failed.get("passes", 0.0))
        fails = float(failed.get("fails", 0.0))
        total = passes + fails
        err_rate = (passes / total * 100.0) if total > 0 else 0.0

    return {
        "scenario": os.path.splitext(os.path.basename(filepath))[0],
        "count": count,
        "rps": rps,
        "avg": avg_ms,
        "med": med_ms,
        "p90": p90_ms,
        "p95": p95_ms,
        "max": max_ms,
        "err_rate": err_rate,
    }


def parse_docker_stats(csv_path):
    stats = {}
    if not os.path.exists(csv_path):
        return stats

    with open(csv_path, "r", encoding="utf-8") as f:
        reader = csv.DictReader(f)
        for row in reader:
            name = row.get("container")
            if not name:
                continue
            try:
                cpu = float((row.get("cpu_perc") or "0").replace("%", "").strip())
            except ValueError:
                cpu = 0.0
            try:
                mem_p = float((row.get("mem_perc") or "0").replace("%", "").strip())
            except ValueError:
                mem_p = 0.0
            mem_usage = (row.get("mem_usage") or "").split("/")[0].strip()

            entry = stats.setdefault(
                name, {"cpus": [], "max_mem_p": -1.0, "max_mem_usage": "N/A"}
            )
            entry["cpus"].append(cpu)
            if mem_p >= entry["max_mem_p"]:
                entry["max_mem_p"] = mem_p
                entry["max_mem_usage"] = mem_usage

    summary = {}
    for name, val in stats.items():
        cpus = val["cpus"]
        summary[name] = {
            "avg_cpu": sum(cpus) / len(cpus) if cpus else 0.0,
            "max_cpu": max(cpus) if cpus else 0.0,
            "max_mem_usage": val["max_mem_usage"],
            "max_mem_p": max(val["max_mem_p"], 0.0),
        }
    return summary


def main():
    if len(sys.argv) < 2:
        print("Uzycie: python3 performance-tests/report.py <katalog_wynikow>")
        sys.exit(1)

    out_dir = sys.argv[1]
    json_files = sorted(glob.glob(os.path.join(out_dir, "*.json")))
    if not json_files:
        print(f"Brak plikow JSON w katalogu: {out_dir}")
        sys.exit(1)

    rows = [parse_k6_json(p) for p in json_files]
    docker_stats = parse_docker_stats(os.path.join(out_dir, "docker-stats.csv"))

    lines = [
        f"# Wyniki testów wydajnościowych K6 (`{os.path.basename(os.path.normpath(out_dir))}`)",
        "",
        "## Podsumowanie scenariuszy K6",
        "",
        "| Scenariusz | Żądania | RPS (1/s) | Avg (ms) | Mediana (ms) | p90 (ms) | p95 (ms) | Max (ms) | Błędy (%) |",
        "| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |",
    ]

    for r in rows:
        lines.append(
            f"| `{r['scenario']}` | {r['count']} | {r['rps']:.2f} | "
            f"{r['avg']:.2f} | {r['med']:.2f} | {r['p90']:.2f} | "
            f"{r['p95']:.2f} | {r['max']:.2f} | {r['err_rate']:.2f}% |"
        )

    if docker_stats:
        lines.extend(
            [
                "",
                "## Zużycie zasobów Docker (`docker stats`)",
                "",
                "| Kontener | Śr. CPU (%) | Max CPU (%) | Szczytowe zużycie RAM | Max RAM (%) |",
                "| :--- | ---: | ---: | ---: | ---: |",
            ]
        )
        for cname in sorted(docker_stats.keys()):
            st = docker_stats[cname]
            lines.append(
                f"| `{cname}` | {st['avg_cpu']:.2f}% | {st['max_cpu']:.2f}% | "
                f"{st['max_mem_usage']} | {st['max_mem_p']:.2f}% |"
            )

    md_content = "\n".join(lines)
    summary_path = os.path.join(out_dir, "summary.md")
    with open(summary_path, "w", encoding="utf-8") as f:
        f.write(md_content)

    print(md_content)
    print(f"Zapisano raport do pliku: {summary_path}")


if __name__ == "__main__":
    main()
