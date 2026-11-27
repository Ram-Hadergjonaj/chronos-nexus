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


def generate_regional(directory, name, planets, degree):
    rng = random.Random(17)
    regions = {"small": 2, "medium": 4, "large": 8, "extreme": 12}[name]
    borders = [sector * planets // regions for sector in range(regions + 1)]
    with (directory / (name + ".scenario")).open("x", encoding="utf-8", newline="\n") as out:
        def row(*fields):
            print(*fields, sep="|", file=out)

        row("resource", "food", 1)
        row("resource", "medicine", 5)
        for sector, (start, end) in enumerate(zip(borders, borders[1:])):
            resource = "medicine" if sector % 2 else "food"
            for i in range(start, end):
                row("location", f"P{i}", "PLANET", i - start, sector, 0, rng.randint(60, 8000), 2, 1, 3)
                row("stock", f"P{i}", resource, 16, int(i % 37 == 0), int(i % 29 == 0), 1, 64)
                for j in range(degree):
                    step = (j // 2 + 1) * (1 if j % 2 == 0 else -1)
                    target = start + (i - start + step) % (end - start)
                    if j == degree - 1 and i == start:
                        target = borders[(sector + 1) % regions]
                    duration = abs(step) + (rng.randint(0, 2) if j > 1 else 0)
                    row("route", f"R{i}-{j}", f"P{i}", f"P{target}", "STANDARD", abs(step),
                        duration, abs(step), round(rng.random() / 10, 3), 5 if j == 0 else 8, 0.999, "true", 0)
            for ship in range(3):
                row("ship", f"S{sector}-{ship}", f"P{start}", 6, planets * 4, planets * 4,
                    1, ship % 2, 1, 1 + ship / 4, f"zone{sector}")
        for i in range(planets // 2):
            sector = (i // 3) % regions
            wave = i // (3 * regions)
            origin = borders[sector] + wave
            row("mission", f"M{i}", f"P{origin}", f"P{origin + 1}", "medicine" if sector % 2 else "food",
                4, 20 + wave * 6, 1, 1, 0.9, f"zone{sector}")
        row("route-status", 2, "R2-0", "false")
        row("route-status", 8, "R2-0", "true")
        row("settings", 0, 0, 1)


if __name__ == "__main__":
    destination = Path(sys.argv[1])
    destination.mkdir(parents=True, exist_ok=True)
    generator = {"regional": generate_regional, "original": generate}[sys.argv[2] if len(sys.argv) > 2 else "original"]
    for size, n, degree in [("small", 100, 5), ("medium", 1000, 10),
                            ("large", 10000, 10), ("extreme", 100000, 10)]:
        generator(destination, size, n, degree)
