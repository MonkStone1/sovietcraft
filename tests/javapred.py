"""
Компилятор простых java-предикатов в python.

Часть логики мода — чистые функции от координат (`CityGeometry.surface()`,
`CityGeometry.isNearBuilding()`). Чтобы тесты проверяли настоящий код, а не его
пересказ, тело метода читается из исходника и транслируется в питон. Поддержан
ровно тот минимум синтаксиса, который там используется: объявления int,
`if (...) return ...;`, `return ...;`, `for (T x : ARRAY) { ... }`, арифметика,
сравнения, `&&`/`||`/`!`, тернарник, `Math.abs`, `Math.floorMod`, обращение к
элементам массива `kh[0]` и полям `in.bx`, ссылки на константы палитры
(`s(Blocks.X)`, `GRASS`, …).

Если метод переделают во что-то более сложное — транслятор бросит
UnsupportedPredicate с понятным сообщением, и тест упадёт: это лучше, чем молча
проверять устаревшую копию логики.
"""

import ast
import math
import re


class UnsupportedPredicate(Exception):
    pass


_ALLOWED_NODES = (
    ast.Module, ast.FunctionDef, ast.arguments, ast.arg, ast.If, ast.Return,
    ast.For, ast.Assign, ast.Name, ast.Constant, ast.Load, ast.Store,
    ast.BoolOp, ast.And, ast.Or, ast.UnaryOp, ast.Not, ast.USub,
    ast.BinOp, ast.Add, ast.Sub, ast.Mult, ast.Div, ast.FloorDiv, ast.Mod,
    ast.BitAnd, ast.BitOr, ast.LShift, ast.RShift, ast.Compare, ast.Eq,
    ast.NotEq, ast.Lt, ast.LtE, ast.Gt, ast.GtE, ast.IfExp, ast.Call, ast.Expr,
    ast.Tuple, ast.Raise, ast.Subscript, ast.Attribute, ast.Slice,
)
_ALLOWED_FUNCS = {"abs", "floormod", "min", "max", "AssertionError"}

_PALETTE_CALL = re.compile(r"\bs\(\s*Blocks\.(\w+)\s*\)")


# --------------------------------------------------------------- выражения

def _top_level(expr, char):
    """Индекс первого вхождения char вне скобок и строк, либо -1."""
    depth = 0
    in_str = None
    for i, ch in enumerate(expr):
        if in_str:
            if ch == in_str and (i == 0 or expr[i - 1] != "\\"):
                in_str = None
            continue
        if ch in "\"'":
            in_str = ch
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
        elif depth == 0 and ch == char:
            return i
    return -1


def _split_ternary(expr):
    q = _top_level(expr, "?")
    if q < 0:
        return None
    rest = expr[q + 1:]
    colon = _top_level(rest, ":")
    if colon < 0:
        raise UnsupportedPredicate(f"нет ':' в тернарнике: {expr}")
    return expr[:q], rest[:colon], rest[colon + 1:]


def translate_expr(expr, palette):
    """Java-выражение → python-выражение (только разрешённый синтаксис)."""
    expr = re.sub(r"\s+", " ", expr).strip()
    tern = _split_ternary(expr)
    if tern:
        cond, yes, no = tern
        return (f"({translate_expr(yes, palette)} if {translate_expr(cond, palette)}"
                f" else {translate_expr(no, palette)})")

    expr = _PALETTE_CALL.sub(r"'\1'", expr)
    expr = re.sub(r"Math\.abs\s*\(", "abs(", expr)
    expr = re.sub(r"Math\.floorMod\s*\(", "floormod(", expr)
    expr = re.sub(r"Math\.(min|max)\s*\(", r"\1(", expr)
    expr = re.sub(r"\(\s*(?:int|long|short|byte)\s*\)", "", expr)
    for name in palette:
        expr = re.sub(r"(?<![\w'«])" + re.escape(name) + r"(?![\w'»])", f"'{name}'", expr)
    expr = expr.replace("&&", " and ").replace("||", " or ")
    expr = re.sub(r"!(?![=])", " not ", expr)
    expr = re.sub(r"\btrue\b", "True", expr)
    expr = re.sub(r"\bfalse\b", "False", expr)
    return expr.strip()


# --------------------------------------------------------------- операторы

_DECL = re.compile(r"^(?:final\s+)?(?:int|long|double|float|boolean|byte|short|var|char)\s+")


def _matching(text, open_at, open_ch, close_ch):
    depth = 0
    for i in range(open_at, len(text)):
        if text[i] == open_ch:
            depth += 1
        elif text[i] == close_ch:
            depth -= 1
            if depth == 0:
                return i
    raise UnsupportedPredicate(f"не закрыта {open_ch}")


def _parse_into(text, palette, lines, indent, declared):
    text = text.replace("\r", "")
    i = 0
    while i < len(text):
        while i < len(text) and text[i] in " \t\n;":
            i += 1
        if i >= len(text):
            break
        rest = text[i:]

        if rest.startswith("}"):
            raise UnsupportedPredicate("неожиданная закрывающая скобка")

        if rest.startswith("for"):
            header_open = text.index("(", i)
            header_close = _matching(text, header_open, "(", ")")
            header = text[header_open + 1:header_close]
            name = _enhanced_for_var(header)
            pyvar = _py_name(name)
            declared.add(pyvar)
            array = header.split(":", 1)[1].strip()
            lines.append("    " * indent + f"for {pyvar} in {translate_expr(array, palette)}:")
            body_start = _skip_spaces(text, header_close + 1)
            if text[body_start] != "{":
                raise UnsupportedPredicate("for без блока { }")
            body_end = _matching(text, body_start, "{", "}")
            body = text[body_start + 1:body_end]
            if pyvar != name:
                body = re.sub(r"\b" + re.escape(name) + r"\b", pyvar, body)
            _parse_into(body, palette, lines, indent + 1, declared)
            i = body_end + 1
            continue

        if rest.startswith("if"):
            cond_open = text.index("(", i)
            cond_close = _matching(text, cond_open, "(", ")")
            cond = text[cond_open + 1:cond_close]
            lines.append("    " * indent + f"if {translate_expr(cond, palette)}:")
            body_start = _skip_spaces(text, cond_close + 1)
            if text[body_start] == "{":
                body_end = _matching(text, body_start, "{", "}")
                _parse_into(text[body_start + 1:body_end], palette, lines, indent + 1, declared)
                i = body_end + 1
            else:
                semi = text.find(";", body_start)
                stmt_end = len(text) if semi < 0 else semi
                _parse_into(text[body_start:stmt_end], palette, lines, indent + 1, declared)
                i = stmt_end + 1
            continue

        semi = text.find(";", i)
        stmt_end = len(text) if semi < 0 else semi
        stmt = text[i:stmt_end].strip()
        i = stmt_end + 1

        if stmt.startswith("return"):
            lines.append("    " * indent + f"return {translate_expr(stmt[6:], palette)}")
        elif _DECL.match(stmt):
            decl = _DECL.sub("", stmt)
            for piece in decl.split(","):
                if "=" not in piece:
                    raise UnsupportedPredicate(f"объявление без значения: {piece}")
                name, value = piece.split("=", 1)
                name = name.strip()
                declared.add(name)
                lines.append("    " * indent + f"{name} = {translate_expr(value, palette)}")
        else:
            raise UnsupportedPredicate(f"неподдержанный оператор: {stmt}")


_PY_KEYWORDS = {"in", "is", "not", "and", "or", "if", "else", "for", "while",
                "class", "def", "return", "lambda", "with", "as", "assert", "del",
                "from", "import", "global", "nonlocal", "pass", "raise", "try",
                "except", "finally", "yield", "True", "False", "None"}


def _py_name(name):
    """Java-имя переменной, пригодное в питоне (in → in_)."""
    return name + "_" if name in _PY_KEYWORDS else name


def _skip_spaces(text, i):
    while i < len(text) and text[i] in " \t\r\n":
        i += 1
    return i


def _enhanced_for_var(header):
    left, sep, right = header.partition(":")
    if not sep:
        raise UnsupportedPredicate(f"не enhanced-for: {header}")
    tokens = left.split()
    if not tokens:
        raise UnsupportedPredicate(f"пустая переменная цикла: {header}")
    return tokens[-1]


def translate_body(body, palette):
    lines, declared = [], set()
    _parse_into(body, palette, lines, 1, declared)
    if not any(line.strip().startswith("return") for line in lines):
        raise UnsupportedPredicate("в теле нет return")
    return "\n".join(lines), declared


# ---------------------------------------------------------------- проверка

def _validate(tree, allowed_names):
    for node in ast.walk(tree):
        if not isinstance(node, _ALLOWED_NODES):
            raise UnsupportedPredicate(f"запрещённая конструкция: {type(node).__name__}")
        if isinstance(node, ast.Call):
            if not (isinstance(node.func, ast.Name) and node.func.id in _ALLOWED_FUNCS):
                raise UnsupportedPredicate("вызов неразрешённой функции")
        if isinstance(node, ast.Name) and isinstance(node.ctx, ast.Load):
            if node.id not in allowed_names:
                raise UnsupportedPredicate(f"неизвестное имя: {node.id}")


def compile_predicate(body, palette, params, env=None):
    """
    Собирает из java-тела питон-функцию f(*params).

    palette — имена констант палитры (LINE, ROAD, GRASS, …);
    params  — имена параметров метода;
    env     — значения констант/массивов класса, доступные телу (KHRUSH, KH_LEN, …).
    """
    env = dict(env or {})
    source, declared = translate_body(body, palette)
    allowed = set(params) | declared | _ALLOWED_FUNCS | set(env)
    code = f"def _pred({', '.join(params)}):\n{source}\n    raise AssertionError('нет return')\n"
    tree = ast.parse(code)
    _validate(tree, allowed)

    namespace = {
        "abs": abs,
        "min": min,
        "max": max,
        "floormod": lambda a, b: int(a - math.floor(a / b) * b),
        "__builtins__": {},
    }
    namespace.update(env)
    exec(compile(code, "<java-predicate>", "exec"), namespace)  # noqa: S102 — только сгенерированный код
    fn = namespace["_pred"]
    fn.source = code
    return fn
