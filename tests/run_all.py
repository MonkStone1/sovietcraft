#!/usr/bin/env python3
"""
Запуск всех тестов проекта: python3 tests/run_all.py

Тесты не требуют JDK, Gradle и Minecraft — они читают исходники и ресурсы мода.
Совместимы и с pytest: `pytest tests`.
"""

import importlib
import pathlib
import sys
import traceback

TESTS_DIR = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(TESTS_DIR))


def discover():
    mods = []
    for path in sorted(TESTS_DIR.glob("test_*.py")):
        mods.append(path.stem)
    return mods


def main(argv):
    only = argv[1:]
    mods = [m for m in discover() if not only or any(o in m for o in only)]
    passed = failed = 0
    failures = []
    for name in mods:
        module = importlib.import_module(name)
        tests = [(n, getattr(module, n)) for n in dir(module) if n.startswith("test_")]
        print(f"\n{name}: {len(tests)} тестов")
        for test_name, fn in tests:
            try:
                fn()
                passed += 1
                print(f"  [PASS] {test_name}")
            except Exception as exc:  # noqa: BLE001
                failed += 1
                failures.append((name, test_name, exc))
                print(f"  [FAIL] {test_name}: {exc}")
                if not isinstance(exc, AssertionError):
                    traceback.print_exc()
    print(f"\nИтого: {passed} прошло, {failed} упало")
    if failures:
        print("\nПровалы:")
        for mod, test, exc in failures:
            print(f"  {mod}.{test}: {exc}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
