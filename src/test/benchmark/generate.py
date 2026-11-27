"""Generate deterministic UTF-8 scenarios for the integrated baseline benchmark."""
from pathlib import Path
import random
import sys


def generate(directory, name, planets, degree):
    rng = random.Random(17)
    with (directory / (name + ".scenario")).open("x", encoding="utf-8", newline="\n") as out:
        def row(*fields):
            print(*fields, sep="|", file=out)

        for i in range(planets):
            row("location", f"P{i}", "PLANET", i, 0, 0, rng.randint(50, 5000), 2, 1, 2)
            consumption = 1 if i % 29 == 0 else 0
            row("stock", f"P{i}", "food", 16, 0, consumption, 1, 64)
            for j in range(degree):
                step = (j // 2 + 1) * (1 if j % 2 == 0 else -1)
                duration = abs(step) + (rng.randint(0, 2) if j >= 2 else 0)
                row("route", f"R{i}-{j}", f"P{i}", f"P{(i + step) % planets}", "STANDARD",
                    abs(step), duration, abs(step), round(rng.random() / 10, 3), 6, 0.995, "true", 0)
        for ship in ("S1", "S2"):
            row("ship", ship, "P0", 6, planets * 4, planets * 4, 1, 1, 1, 1)
        for i in range(planets // 2):
            origin = i // 2
            row("mission", f"M{i}", f"P{origin}", f"P{origin + 1}", "food", 4, 20 + i * 3, 1, 1, 0.9)
        row("route-status", 4, "R3-0", "false")
        row("route-status", 7, "R3-0", "true")
        row("settings", 0, 0, 1)


if __name__ == "__main__":
    destination = Path(sys.argv[1])
    destination.mkdir(parents=True, exist_ok=True)
    for size, n, degree in [("small", 100, 5), ("medium", 1000, 10),
                            ("large", 10000, 10), ("extreme", 100000, 10)]:
        generate(destination, size, n, degree)
