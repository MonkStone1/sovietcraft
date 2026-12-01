"""
Связка «java-регистрации ↔ ресурсы ↔ локализация».

Самая частая причина «мод запустился, а в игре сломано» — зарегистрированный
предмет без модели/текстуры, забытый ключ lang, звук без .ogg или плакат без
картинки. Здесь это ловится без запуска игры: имена берутся из ModBlocks /
ModItems / ModEntities / ModSounds, а файлы — из src/main/resources.
"""

import json
import pathlib
import re

import javasrc

ASSETS = javasrc.ASSETS
TEXTURES = ASSETS / "textures"
MODELS = ASSETS / "models"
LANG = ASSETS / "lang"
SOUNDS = ASSETS / "sounds.json"
DATA = javasrc.DATA


# ------------------------------------------------------------------- утилиты

def load_json(path):
    return json.loads(pathlib.Path(path).read_text(encoding="utf-8"))


def load_json_unique(path):
    """Загружает JSON и падает на повторяющихся ключах (json обыно молча съедает их)."""
    dupes = []

    def hook(pairs):
        seen = set()
        for key, _ in pairs:
            if key in seen:
                dupes.append(key)
            seen.add(key)
        return dict(pairs)

    data = json.loads(pathlib.Path(path).read_text(encoding="utf-8"), object_pairs_hook=hook)
    assert not dupes, f"{path}: повторяющиеся ключи {dupes}"
    return data


def mod_blocks():
    text = javasrc.read_java("ModBlocks")
    names = re.findall(r'\bblock\(\s*"([a-z0-9_]+)"\s*,\s*new\s+(\w+)\(', javasrc.strip_comments(text))
    assert names, "не нашёл регистраций block(...) в ModBlocks.java"
    return names


def mod_items():
    text = javasrc.read_java("ModItems")
    names = re.findall(r'\bregister\(\s*"([a-z0-9_]+)"', javasrc.strip_comments(text))
    assert names, "не нашёл регистраций register(...) в ModItems.java"
    return names


def mod_entities():
    text = javasrc.read_java("ModEntities")
    clean = javasrc.strip_comments(text)
    names = re.findall(r'\bregister\(\s*"([a-z0-9_]+)"', clean)
    names += re.findall(r'fromNamespaceAndPath\([^,]+,\s*"([a-z0-9_]+)"\)', clean)
    return sorted(set(names))


def mod_sounds():
    text = javasrc.read_java("ModSounds")
    return re.findall(r'\bregister\(\s*"([a-z0-9_]+)"', javasrc.strip_comments(text))


def lang(name):
    return load_json_unique(LANG / f"{name}.json")


# ---------------------------------------------- предметы, блоки, их ресурсы

def test_mod_json_files_are_valid():
    """Все наши json-файлы должны парситься и не иметь дублей ключей."""
    files = sorted(ASSETS.rglob("*.json")) + sorted(DATA.rglob("*.json"))
    files.append(javasrc.RES_DIR / "fabric.mod.json")
    assert len(files) > 20, "подозрительно мало json-файлов мода"
    for path in files:
        load_json_unique(path)


def test_every_block_has_state_model_and_item():
    for name, block_class in mod_blocks():
        assert (ASSETS / "blockstates" / f"{name}.json").exists(), f"нет blockstates/{name}.json"
        assert (MODELS / "block" / f"{name}.json").exists(), f"нет models/block/{name}.json"
        assert (MODELS / "item" / f"{name}.json").exists(), f"нет models/item/{name}.json (предмет-блок)"
        assert (javasrc.MAIN_PKG / "blocks" / f"{block_class}.java").exists(), (
            f"класс {block_class} для блока {name} не найден в ru/sovietcraft/blocks")
        blockstate = load_json(ASSETS / "blockstates" / f"{name}.json")
        variants = blockstate.get("variants") or blockstate.get("multipart")
        assert variants, f"blockstates/{name}.json пустой: ни variants, ни multipart"
        for variant in (blockstate.get("variants") or {}).values():
            model = variant.get("model", "")
            if model.startswith("sovietcraft:"):
                path = MODELS / (model.split(":", 1)[1] + ".json")
                assert path.exists(), f"blockstates/{name}.json ссылается на отсутствующую {model}"


def test_every_item_has_model():
    for name in mod_items():
        assert (MODELS / "item" / f"{name}.json").exists(), f"нет models/item/{name}.json"
    for name, _ in mod_blocks():
        assert (MODELS / "item" / f"{name}.json").exists(), f"нет models/item/{name}.json"


def test_models_reference_existing_textures():
    """Любая ссылка sovietcraft:<путь> в модели должна вести на существующий файл."""
    checked = 0
    for model in sorted(MODELS.rglob("*.json")):
        data = load_json(model)
        refs = []
        if isinstance(data.get("parent"), str):
            refs.append(data["parent"])
        refs += [v for v in (data.get("textures") or {}).values() if isinstance(v, str)]
        for element in data.get("elements") or []:
            for face in (element.get("faces") or {}).values():
                tex = face.get("texture")
                if isinstance(tex, str) and not tex.startswith("#"):
                    refs.append(tex)
        for ref in refs:
            if not ref.startswith("sovietcraft:"):
                continue  # minecraft:... лежит в jar игры, проверить нечем
            part = ref.split(":", 1)[1]
            candidates = [TEXTURES / f"{part}.png", MODELS / f"{part}.json",
                          MODELS / "block" / f"{part}.json", MODELS / "item" / f"{part}.json"]
            assert any(p.exists() for p in candidates), (
                f"{model.relative_to(javasrc.ROOT)} ссылается на {ref}, а такого файла нет")
            checked += 1
    assert checked, "не проверил ни одной ссылки на текстуры — сломался разбор моделей"


def test_item_models_have_real_textures():
    """У всех предметов с моделью item/generated должна быть своя текстура слоя."""
    for name in [n for n in mod_items()] + [n for n, _ in mod_blocks()]:
        data = load_json(MODELS / "item" / f"{name}.json")
        if data.get("parent") == "minecraft:item/generated":
            layer = (data.get("textures") or {}).get("layer0", "")
            assert layer.startswith("sovietcraft:item/"), f"models/item/{name}.json: странный layer0={layer!r}"
            path = TEXTURES / (layer.split(":", 1)[1] + ".png")
            assert path.exists(), f"нет текстуры {path.relative_to(javasrc.ROOT)}"


# ------------------------------------------------------------- локализация

def test_lang_keys_cover_all_items_and_blocks():
    for code in ("ru_ru", "en_us"):
        translations = lang(code)
        for name in mod_items():
            key = f"item.sovietcraft.{name}"
            assert key in translations, f"{code}: нет перевода {key}"
            assert translations[key].strip(), f"{code}: пустой перевод {key}"
        for name, _ in mod_blocks():
            key = f"block.sovietcraft.{name}"
            assert key in translations, f"{code}: нет перевода {key}"
            assert translations[key].strip(), f"{code}: пустой перевод {key}"


def test_lang_files_have_same_keys():
    ru, en = lang("ru_ru"), lang("en_us")
    assert set(ru) == set(en), (
        f"ключи ru_ru и en_us расходятся: только ru {sorted(set(ru) - set(en))}, "
        f"только en {sorted(set(en) - set(ru))}")


def test_entities_are_translated():
    translations = lang("ru_ru")
    for name in mod_entities():
        key = f"entity.sovietcraft.{name}"
        if name == "seat":
            continue  # служебная невидимая сидушка, в интерфейс не попадает
        assert key in translations, f"нет перевода {key}"


def test_medal_textures_exist():
    """У каждой медали из Medals.Medal должны быть иконки active и _off."""
    medals_src = javasrc.strip_comments(javasrc.read_java("Medals"))
    enum_body = javasrc.method_body(medals_src, "public enum Medal")
    ids = [m.lower() for m in re.findall(r"^\s*([A-Z0-9_]+)\s*\(", enum_body, re.M)]
    assert len(ids) >= 30, f"мало медалей: {len(ids)}"
    folder = TEXTURES / "gui" / "medals"
    for mid in ids:
        assert (folder / f"{mid}.png").exists(), f"нет текстуры медали {mid}.png"
        assert (folder / f"{mid}_off.png").exists(), f"нет текстуры медали {mid}_off.png"


# -------------------------------------------------------------------- звуки

def test_sound_events_exist_for_registered_events():
    events = load_json_unique(SOUNDS)
    for name in mod_sounds():
        assert name in events, f"ModSounds регистрирует {name}, а в sounds.json такого события нет"


def test_sound_files_exist():
    folder = ASSETS / "sounds"
    for event, data in load_json_unique(SOUNDS).items():
        for sound in data.get("sounds", []):
            name = sound["name"]
            if not name.startswith("sovietcraft:"):
                continue  # ванильные звуки берём из игры
            path = folder / (name.split(":", 1)[1] + ".ogg")
            assert path.exists(), f"событие {event} ссылается на отсутствующий {path.name}"


def test_subtitles_are_translated():
    ru, en = lang("ru_ru"), lang("en_us")
    for event, data in load_json_unique(SOUNDS).items():
        subtitle = data.get("subtitle")
        if not subtitle:
            continue
        assert subtitle in ru, f"нет ключа субтитра {subtitle} в ru_ru"
        assert subtitle in en, f"нет ключа субтитра {subtitle} в en_us"


# ------------------------------------------------------------------ картин

def test_painting_variants_have_textures():
    variants = sorted((DATA / "painting_variant").glob("*.json"))
    assert variants, "нет ни одного painting_variant"
    for path in variants:
        data = load_json(path)
        asset = data.get("asset_id", "")
        assert asset.startswith("sovietcraft:"), f"{path.name}: asset_id={asset!r}"
        picture = TEXTURES / "painting" / (asset.split(":", 1)[1] + ".png")
        assert picture.exists(), f"нет картинки {picture.relative_to(javasrc.ROOT)} для {path.name}"
        assert data.get("width", 0) > 0 and data.get("height", 0) > 0, f"{path.name}: нулевой размер"
        assert data.get("title"), f"{path.name}: нет названия"


# ------------------------------------------------------------ лут и прочее

def test_every_block_has_loot_table():
    for name, _ in mod_blocks():
        path = DATA / "loot_table" / "blocks" / f"{name}.json"
        assert path.exists(), f"нет лут-таблицы для блока {name} — блок выпадет пустым"
        data = load_json(path)
        entries = json.dumps(data, ensure_ascii=False)
        assert f"sovietcraft:{name}" in entries, (
            f"лут-таблица {name} не выдаёт сам блок sovietcraft:{name}")


def test_registry_names_are_unique():
    blocks = [n for n, _ in mod_blocks()]
    items = mod_items()
    assert len(blocks) == len(set(blocks)), "дубли в ModBlocks"
    assert len(items) == len(set(items)), "дубли в ModItems"
    overlap = set(blocks) & set(items)
    assert not overlap, f"имена блоков и предметов совпадают: {sorted(overlap)}"
    for name in blocks + items:
        assert re.fullmatch(r"[a-z0-9_]+", name), f"плохое имя регистрации: {name}"


def test_mod_metadata_is_complete():
    meta = load_json(javasrc.RES_DIR / "fabric.mod.json")
    assert meta["id"] == "sovietcraft"
    assert meta.get("version") == "${version}", "версия должна подставляться из gradle"
    assert meta.get("icon") and (javasrc.RES_DIR / meta["icon"]).exists(), "нет иконки мода"
    for kind, entrypoints in (meta.get("entrypoints") or {}).items():
        roundtrip = entrypoints
        if isinstance(roundtrip, dict):
            roundtrip = [v for values in roundtrip.values() for v in values]
        for entry in roundtrip:
            if isinstance(entry, dict):
                entry = entry.get("value", "")
            class_name = entry.split("::")[0]
            path = javasrc.JAVA_DIR / (class_name.replace(".", "/") + ".java")
            assert path.exists(), f"entrypoint {kind}:{entry} — нет файла {path.relative_to(javasrc.ROOT)}"
    for dep in ("fabricloader", "minecraft", "java", "fabric-api"):
        assert dep in meta["depends"], f"в depends нет {dep}"
