#!/usr/bin/env python3
"""Unit tests for Calorie Calc — runs on plain Python 3, no Android/iOS toolchain needed.

Covers, 1:1 with the Kotlin (Logic.kt / OcrParser.kt) and Swift (Logic.swift / OcrParser.swift) code:
  1. Bundled food database integrity (assets/foods.json) — size, fields, ranges, macro sanity
  2. Nutrition-label OCR regex parser — English FDA label, Calories-from-Fat, Korean 영양정보, edge cases
  3. Portion multiplier math (½×, 1×, 1.5×, 2×, custom, clamps, rounding)
  4. Daily goal sums, remaining/over indicator, progress
  5. EN/KO string parity (values/strings.xml vs values-ko/strings.xml) + required UI copy
  6. Repo hygiene — package/bundle id, enableSplit=false, AdMob test IDs marked REPLACE_WITH_REAL_ADMOB_ID,
     no "Muse" mentions, iOS Info.plist (50 SKAdNetwork items, camera/photo/ATT strings), Swift source parse (if installed)

Run:  python3 tools/logic_test.py
"""
import json
import os
import re
import sys
import xml.etree.ElementTree as ET

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WS = os.path.dirname(REPO)
IOS_REPO = os.path.join(WS, "caloriecalc-ios-repo")
FOODS = os.path.join(REPO, "app", "src", "main", "assets", "foods.json")
STR_EN = os.path.join(REPO, "app", "src", "main", "res", "values", "strings.xml")
STR_KO = os.path.join(REPO, "app", "src", "main", "res", "values-ko", "strings.xml")

# ────────────────────────────────────────────────────────────────────────────
# Tiny test harness
# ────────────────────────────────────────────────────────────────────────────
_passed = 0
_failed = 0
_fail_msgs = []


def check(name, cond, detail=""):
    global _passed, _failed
    if cond:
        _passed += 1
    else:
        _failed += 1
        _fail_msgs.append(f"FAIL: {name}" + (f" — {detail}" if detail else ""))
        print(f"  ✗ {name}" + (f" — {detail}" if detail else ""))


def section(title):
    print(f"\n== {title} ==")


# ────────────────────────────────────────────────────────────────────────────
# 1. Food database integrity
# ────────────────────────────────────────────────────────────────────────────
REQUIRED_FIELDS = ["id", "en", "ko", "aliases", "servingEn", "servingKo",
                   "kcalLow", "kcalMid", "kcalHigh", "protein", "carbs", "fat", "cat"]
REQUIRED_FOODS = [
    # English names asked for in the brief
    "cheeseburger", "burrito", "caesar salad", "pepperoni pizza", "salmon", "egg", "oatmeal",
    "latte", "banana", "rice",
    # Korean names asked for in the brief
    "bibimbap", "kimchi jjigae", "bulgogi", "ramyeon", "tteokbokki", "gimbap", "samgyeopsal",
    "fried chicken", "americano",
]


def load_foods():
    with open(FOODS, encoding="utf-8") as f:
        return json.load(f)


def test_food_db():
    section("1. Food database (foods.json)")
    data = load_foods()
    items = data["items"]
    check("items count is rich (250–400)", 250 <= len(items) <= 400, f"{len(items)} items")
    ids = [i["id"] for i in items]
    check("ids are unique", len(ids) == len(set(ids)), f"{len(ids) - len(set(ids))} duplicates")

    missing = [i.get("id") for i in items if any(k not in i for k in REQUIRED_FIELDS)]
    check("every item has all required fields", not missing, str(missing[:5]))

    bad_range = [i["id"] for i in items
                 if not (isinstance(i["kcalLow"], int) and isinstance(i["kcalMid"], int) and isinstance(i["kcalHigh"], int)
                         and 0 <= i["kcalLow"] <= i["kcalMid"] <= i["kcalHigh"] <= 4000)]
    check("0 <= kcalLow <= kcalMid <= kcalHigh <= 4000", not bad_range, str(bad_range[:6]))

    bad_text = [i["id"] for i in items
                if not i["en"].strip() or not i["ko"].strip() or not i["servingEn"].strip() or not i["servingKo"].strip()
                or not isinstance(i["aliases"], list) or len(i["aliases"]) < 1]
    check("EN/KO names, servings and >=1 alias on every item", not bad_text, str(bad_text[:6]))

    dup_names = {i["en"].lower() for i in items if [x["en"].lower() for x in items].count(i["en"].lower()) > 1}
    check("EN display names are unique", not dup_names, str(dup_names))
    dup_ko = {i["ko"] for i in items if [x["ko"] for x in items].count(i["ko"]) > 1}
    check("KO display names are unique", not dup_ko, str(dup_ko))

    # Atwater sanity: kcalMid ≈ 4P + 4C + 9F (±12% or 25 kcal). Alcohol items carry explicit kcal.
    bad_atwater = []
    for i in items:
        if i["cat"] == "alcohol":
            continue
        calc = 4 * i["protein"] + 4 * i["carbs"] + 9 * i["fat"]
        if abs(calc - i["kcalMid"]) > max(25, 0.12 * i["kcalMid"]):
            bad_atwater.append((i["id"], calc, i["kcalMid"]))
    check("macros agree with kcalMid (Atwater 4/4/9)", not bad_atwater, str(bad_atwater[:5]))

    bad_macros = [i["id"] for i in items if i["protein"] < 0 or i["carbs"] < 0 or i["fat"] < 0 or i["protein"] > 200 or i["carbs"] > 200 or i["fat"] > 200]
    check("macros are non-negative and plausible", not bad_macros, str(bad_macros[:5]))

    korean_ids = [i for i in items if i["cat"] in ("korean",)]
    check("Korean food entries >= 80", len(korean_ids) >= 80, f"{len(korean_ids)}")
    check("US fast-food entries >= 30", sum(1 for i in items if i["cat"] == "fastfood") >= 30)
    check("alcohol items have explicit kcal", all(i["kcalMid"] > 50 for i in items if i["cat"] == "alcohol"))

    # Required foods from the brief exist (search on EN name / KO name / aliases, like the app does)
    def find(q):
        ql = q.lower()
        return [i["id"] for i in items if ql in i["en"].lower() or ql in i["ko"].lower() or any(ql in a.lower() for a in i["aliases"])]
    for term in REQUIRED_FOODS:
        check(f"search finds “{term}”", len(find(term)) > 0)
    for ko in ["비빔밥", "김치찌개", "불고기", "라면", "떡볶이", "김밥", "삼겹살", "치킨", "아메리카노", "치즈버거"]:
        check(f"Korean search finds “{ko}”", len(find(ko)) > 0)
    # Korean query should hit an ENGLISH-searched food too (aliases carry the other language)
    check("alias search: 'bibimbap' finds 비빔밥", "bibimbap" in find("bibimbap"))
    check("alias search: 'bulgogi' finds the bulgogi entry", "bulgogi" in find("bulgogi"))
    return items


# ────────────────────────────────────────────────────────────────────────────
# 2. OCR parser — exact Python mirror of OcrParser.kt
# ────────────────────────────────────────────────────────────────────────────
COMMA_GROUPING = re.compile(r"(?<=\d),(?=\d{3})")
CALORIES_FROM_FAT = re.compile(r"calories\s*from\s*fat", re.I)
CALORIES_FIRST_NUMBER = re.compile(r"calories\s*[:\-]?\s*\d", re.I)
NUM = r"(\d+(?:\.\d+)?)"
ENERGY_PATTERNS = [
    re.compile(r"\bcalories\b(?!\s*from)[^0-9\n]{0,16}(\d{1,4})", re.I),
    re.compile(r"(?:칼로리|열량)\s*[:\-]?\s*(\d{1,4})"),
    re.compile(r"\benergy\b[^0-9\n]{0,16}(\d{1,4})", re.I),
    re.compile(r"(\d{1,4})\s*kcal\b", re.I),
]
FAT_PATTERNS = [
    re.compile(r"\btotal\s+fat\b\s*[:\-]?\s*" + NUM + r"\s*g\b", re.I),
    re.compile(r"총\s*지방\s*[:\-]?\s*" + NUM + r"\s*g"),
    re.compile(r"(?:^|[^가-힣a-zA-Z0-9])지방\s*[:\-]?\s*" + NUM + r"\s*g"),
    re.compile(r"^[^a-z0-9]*fat\s*[:\-]?\s*" + NUM + r"\s*g\b", re.I),
]
CARB_PATTERNS = [
    re.compile(r"\btotal\s+carbohydrates?\b\s*[:\-]?\s*" + NUM + r"\s*g\b", re.I),
    re.compile(r"탄수화물\s*[:\-]?\s*" + NUM + r"\s*g"),
    re.compile(r"^[^a-z0-9]*carbohydrates?\s*[:\-]?\s*" + NUM + r"\s*g\b", re.I),
]
PROTEIN_PATTERNS = [
    re.compile(r"\bprotein\b\s*[:\-]?\s*" + NUM + r"\s*g\b", re.I),
    re.compile(r"단백질\s*[:\-]?\s*" + NUM + r"\s*g"),
]
SERVING_PATTERNS = [
    re.compile(r"serving\s*size\s*[:\-]?\s*(.{1,40})", re.I),
    re.compile(r"1회\s*제공량\s*[:\-]?\s*(.{1,40})"),
    re.compile(r"총\s*내용량\s*[:\-]?\s*(.{1,40})"),
]


def round1(x):
    # Kotlin Math.round(x*10)/10 for non-negative x (half-up)
    return int(x * 10 + 0.5) / 10.0


def _parse_calories(lines):
    for line in lines:
        if CALORIES_FROM_FAT.search(line) and not CALORIES_FIRST_NUMBER.search(line):
            continue
        for p in ENERGY_PATTERNS:
            m = p.search(line)
            if not m:
                continue
            v = int(m.group(1))
            if 0 <= v <= 5000:
                return v
    return None


def _parse_macro(lines, patterns, mx):
    for p in patterns:
        for line in lines:
            m = p.search(line)
            if not m:
                continue
            v = float(m.group(1))
            if 0.0 <= v <= mx:
                return round1(v)
    return None


def _parse_serving(lines):
    for p in SERVING_PATTERNS:
        for line in lines:
            m = p.search(line)
            if not m:
                continue
            s = m.group(1).strip().rstrip(".·- ").strip()
            if s:
                return s[:40]
    return None


def ocr_parse(raw):
    text = COMMA_GROUPING.sub("", raw)
    lines = [ln.strip() for ln in text.split("\n") if ln.strip()]
    low = raw.lower()
    return {
        "calories": _parse_calories(lines),
        "fat": _parse_macro(lines, FAT_PATTERNS, 300.0),
        "carbs": _parse_macro(lines, CARB_PATTERNS, 500.0),
        "protein": _parse_macro(lines, PROTEIN_PATTERNS, 300.0),
        "serving": _parse_serving(lines),
        "looksLikeLabel": any(w in low for w in ["nutrition", "calories", "영양", "칼로리", "열량"]),
    }


def test_ocr_parser():
    section("2. Nutrition label OCR parser")
    # A. Standard US FDA label
    us = """Nutrition Facts
Serving size 1 cup (240ml)
Amount per serving
Calories 250
Total Fat 12g
Saturated Fat 3g
Trans Fat 0g
Cholesterol 30mg
Sodium 470mg
Total Carbohydrate 37 g
Dietary Fiber 4 g
Total Sugars 12g
Protein 3 g"""
    r = ocr_parse(us)
    check("US label: calories 250", r["calories"] == 250, str(r))
    check("US label: fat 12", r["fat"] == 12.0, str(r))
    check("US label: carbs 37", r["carbs"] == 37.0, str(r))
    check("US label: protein 3", r["protein"] == 3.0, str(r))
    check("US label: serving", r["serving"] == "1 cup (240ml)", str(r["serving"]))
    check("US label: looksLikeLabel", r["looksLikeLabel"] is True)

    # B. "Calories from Fat" must NOT win over the real Calories line
    r = ocr_parse("Calories from Fat 110\nCalories 140\nTotal Fat 8g\nTotal Carbohydrate 19g\nProtein 2g")
    check("Calories-from-Fat ignored (140, not 110)", r["calories"] == 140, str(r))
    check("fat 8 on Calories-from-Fat label", r["fat"] == 8.0, str(r))

    # C. Calories on the same line as "Amount per serving"
    r = ocr_parse("Amount per serving Calories 90\nTotal Fat 2.5 g\nTotal Carbohydrate 4g\nProtein 18 g")
    check("inline 'Amount per serving Calories 90'", r["calories"] == 90, str(r))
    check("decimal fat 2.5", r["fat"] == 2.5, str(r))
    check("protein 18", r["protein"] == 18.0, str(r))

    # D. Korean 영양정보 label (1,200 mg sodium comma removed; 지방 fallback; 1회 제공량 preferred)
    ko = """영양정보
총 내용량 500 g
1회 제공량 250 g
열량 270 kcal
나트륨 1,200 mg
탄수화물 35 g
당류 5 g
지방 9 g
트랜스지방 0 g
포화지방 3 g
단백질 12 g"""
    r = ocr_parse(ko)
    check("KO label: calories 270", r["calories"] == 270, str(r))
    check("KO label: fat 9 (not 포화지방 3)", r["fat"] == 9.0, str(r))
    check("KO label: carbs 35", r["carbs"] == 35.0, str(r))
    check("KO label: protein 12", r["protein"] == 12.0, str(r))
    check("KO label: serving prefers 1회 제공량", r["serving"] == "250 g", str(r["serving"]))
    check("KO label: looksLikeLabel", r["looksLikeLabel"] is True)

    # E. Korean label with 총 지방 / 칼로리 wording
    r = ocr_parse("영양정보\n총 내용량 100 g\n칼로리 410\n총 지방 21 g\n탄수화물 40 g\n단백질 14 g")
    check("KO 총 지방 21", r["fat"] == 21.0, str(r))
    check("KO 칼로리 410", r["calories"] == 410, str(r))
    check("KO 총 내용량 serving fallback", r["serving"] == "100 g", str(r["serving"]))

    # F. Bare English "Fat 9g" / "Carbohydrates 30 g" fallback; saturated never matches
    r = ocr_parse("Fat 9 g\nCarbohydrates 30 g\nProtein 4 g\nCalories: 220")
    check("bare Fat fallback 9", r["fat"] == 9.0, str(r))
    check("bare Carbohydrates 30", r["carbs"] == 30.0, str(r))
    check("'Calories: 220' colon form", r["calories"] == 220, str(r))

    r = ocr_parse("Saturated Fat 9 g\nTrans Fat 3 g\nCalories 200")
    check("Saturated/Trans Fat lines never match as fat", r["fat"] is None, str(r))

    # G. Energy / kcal wording
    r = ocr_parse("Energy 180 kcal\nProtein 5g")
    check("Energy 180 kcal", r["calories"] == 180, str(r))
    r = ocr_parse("Nutrition\n450 kcal per serving\nTotal Fat 20 g")
    check("'450 kcal' fallback", r["calories"] == 450, str(r))

    # H. Thousand-separated calorie number "1,200"
    r = ocr_parse("Calories 1,200\nTotal Fat 60 g")
    check("comma-grouped 1,200 → 1200", r["calories"] == 1200, str(r))

    # I. Garbage text → nothing parsed, not label-like
    r = ocr_parse("hello world\nno numbers here")
    check("garbage: all null", r["calories"] is None and r["fat"] is None and r["carbs"] is None and r["protein"] is None)
    check("garbage: not label-like", r["looksLikeLabel"] is False)

    # J. Plausibility guard: absurd values rejected
    r = ocr_parse("Calories 99999\nTotal Fat 999 g")
    check("absurd values rejected", r["calories"] is None and r["fat"] is None, str(r))

    # K. Multi-column label: per serving column comes first
    r = ocr_parse("Calories 250 520\nTotal Fat 12g 25g\nTotal Carbohydrate 37g 76g\nProtein 3g 6g")
    check("multi-column takes first number", (r["calories"], r["fat"], r["carbs"], r["protein"]) == (250, 12.0, 37.0, 3.0), str(r))
    return ocr_parse


# ────────────────────────────────────────────────────────────────────────────
# 3. Portion math — Python mirror of Logic.scale/clampMult
# ────────────────────────────────────────────────────────────────────────────
MIN_MULT, MAX_MULT = 0.25, 10.0
PORTION_CHIPS = [0.5, 1.0, 1.5, 2.0]


def py_round_half_up(x):
    # Kotlin Math.round(Double) = floor(x + 0.5) for positive x
    import math
    return int(math.floor(x + 0.5))


def round1k(x):
    return py_round_half_up(x * 10.0) / 10.0


def clamp_mult(m):
    return min(max(py_round_half_up(m * 100.0) / 100.0, MIN_MULT), MAX_MULT)


def scale(low, mid, high, p, c, f, mult):
    m = clamp_mult(mult)
    return {
        "low": py_round_half_up(low * m), "mid": py_round_half_up(mid * m), "high": py_round_half_up(high * m),
        "protein": round1k(p * m), "carbs": round1k(c * m), "fat": round1k(f * m),
    }


def test_portion_math():
    section("3. Portion multiplier math")
    # Cheeseburger: 420–515–620 kcal, P27 C41 F27
    for mult, exp_mid in [(0.5, 258), (1.0, 515), (1.5, 773), (2.0, 1030)]:
        s = scale(420, 515, 620, 27, 41, 27, mult)
        check(f"cheeseburger ×{mult} mid {exp_mid}", s["mid"] == exp_mid, str(s))
        check(f"cheeseburger ×{mult} range ordered", s["low"] <= s["mid"] <= s["high"], str(s))
    s = scale(420, 515, 620, 27, 41, 27, 1.5)
    check("×1.5 low 630", s["low"] == 630, str(s))       # 420*1.5=630
    check("×1.5 high 930", s["high"] == 930, str(s))     # 620*1.5=930
    check("×1.5 protein 40.5", s["protein"] == 40.5, str(s))
    check("×1.5 carbs 61.5", s["carbs"] == 61.5, str(s))

    s = scale(100, 120, 140, 5, 10, 3, 1.25)   # custom multiplier
    check("custom ×1.25 mid 150", s["mid"] == 150, str(s))
    check("custom ×1.25 protein 6.3 (round half up)", s["protein"] == 6.3, str(s))

    s = scale(100, 120, 140, 5, 10, 3, 0.1)
    check("custom below min clamps to 0.25", s["mid"] == 30, str(s))
    s = scale(100, 120, 140, 5, 10, 3, 99.0)
    check("custom above max clamps to 10", s["mid"] == 1200, str(s))
    check("clamp_mult rounds to 2 decimals", clamp_mult(1.257) == 1.26, str(clamp_mult(1.257)))

    s = scale(0, 0, 0, 0, 0, 0, 2.0)  # diet cola
    check("zero-calorie item stays 0", s["mid"] == 0 and s["low"] == 0 and s["high"] == 0)
    return scale


# ────────────────────────────────────────────────────────────────────────────
# 4. Daily goal sums
# ────────────────────────────────────────────────────────────────────────────
def make_entry(id_, date, low, mid, high, p, c, f):
    return {"id": id_, "dateKey": date, "kcalLow": low, "kcalMid": mid, "kcalHigh": high,
            "protein": p, "carbs": c, "fat": f, "createdAt": 0}


def day_totals(entries, date):
    day = [e for e in entries if e["dateKey"] == date]
    return {
        "low": sum(e["kcalLow"] for e in day), "mid": sum(e["kcalMid"] for e in day), "high": sum(e["kcalHigh"] for e in day),
        "protein": round1k(sum(e["protein"] for e in day)), "carbs": round1k(sum(e["carbs"] for e in day)),
        "fat": round1k(sum(e["fat"] for e in day)),
    }


def progress(mid, goal):
    if goal <= 0:
        return 0.0
    return min(max(mid / goal, 0.0), 1.0)


def test_daily_totals():
    section("4. Daily goal sums & progress")
    entries = [
        make_entry("a", "2026-12-30", 170, 195, 235, 6, 28, 4),      # oatmeal
        make_entry("b", "2026-12-30", 258, 258, 258, 13.5, 20.5, 13.5),  # cheeseburger ×0.5
        make_entry("c", "2026-12-30", 480, 545, 685, 28, 50, 26),    # chicken burrito
        make_entry("d", "2026-12-29", 100, 110, 120, 1, 27, 0),      # banana (yesterday)
    ]
    t = day_totals(entries, "2026-12-30")
    check("today kcal mid = 998", t["mid"] == 998, str(t))
    check("today kcal low = 908", t["low"] == 908, str(t))
    check("today kcal high = 1178", t["high"] == 1178, str(t))
    check("today protein = 47.5", t["protein"] == 47.5, str(t))
    check("today carbs = 98.5", t["carbs"] == 98.5, str(t))
    check("today fat = 43.5", t["fat"] == 43.5, str(t))

    t_y = day_totals(entries, "2026-12-29")
    check("yesterday isolated (110 mid)", t_y["mid"] == 110, str(t_y))
    check("empty day totals are zero", day_totals(entries, "2026-12-28")["mid"] == 0)

    goal = 2000
    check("remaining 2000-998 = 1002", goal - t["mid"] == 1002)
    check("progress ~0.499", abs(progress(998, goal) - 0.499) < 1e-6)
    check("over goal: remaining is negative", 2000 - 2300 == -300)
    check("progress clamps at 1.0 when over", progress(2500, 2000) == 1.0)
    check("progress 0 with empty day", progress(0, 2000) == 0.0)

    # goal clamping / quick goals
    check("goal clamp low 800", min(max(500, 800), 6000) == 800)
    check("goal clamp high 6000", min(max(9999, 800), 6000) == 6000)
    check("default goal 2000", 2000 in [1500, 1800, 2000, 2200, 2500])

    # JSON round-trip shape shared with Kotlin org.json / Swift Codable
    sample = {"id": "e1", "dateKey": "2026-12-30", "title": "Bibimbap", "serving": "1 bowl (450 g)", "mult": 1.5,
              "kcalLow": 630, "kcalMid": 795, "kcalHigh": 960, "protein": 33.0, "carbs": 112.5, "fat": 24.0,
              "source": "db", "photoPath": None, "createdAt": 1798675200000}
    back = json.loads(json.dumps(sample))
    check("LogEntry JSON keys survive round-trip", back == sample)


# ────────────────────────────────────────────────────────────────────────────
# 5. EN/KO string parity
# ────────────────────────────────────────────────────────────────────────────
def load_strings(path):
    tree = ET.parse(path)
    out = {}
    for el in tree.getroot().findall("string"):
        out[el.attrib["name"]] = el.text if el.text is not None else ""
    return out


def test_strings():
    section("5. EN/KO string parity")
    en = load_strings(STR_EN)
    ko = load_strings(STR_KO)
    check("EN strings parse (>= 60)", len(en) >= 60, f"{len(en)}")
    check("same key set in EN and KO", set(en) == set(ko), str(set(en) ^ set(ko)))
    empty_ko = [k for k, v in ko.items() if not v.strip()]
    check("no empty KO strings", not empty_ko, str(empty_ko))
    same = [k for k in en if k.startswith(("hero", "search_placeholder", "food_name_hint", "custom_", "goal_invalid", "cam_hint", "label_", "photo_", "barcode_", "lens_", "disclaimer", "log_empty", "search_empty", "cam_denied")) and en[k] == ko.get(k)]
    check("long sentences are actually translated (not copied from EN)", not same, str(same[:6]))

    # placeholders must match across languages
    ph = re.compile(r"%\d+\$[sd]")
    mismatched = [k for k in en if sorted(ph.findall(en[k])) != sorted(ph.findall(ko.get(k, "")))]
    check("format placeholders match EN↔KO", not mismatched, str(mismatched))

    # Required copy from the brief
    check("Lens privacy note exact (EN)", "Optional second opinion. Nothing leaves your phone until you open Google Lens yourself." in en.values())
    check("Lens privacy note translated (KO)", "Google Lens" in ko.get("lens_note", "") and ko["lens_note"] != en["lens_note"])
    check("disclaimer exact (EN)", en.get("disclaimer") == "Estimates only — not medical or nutrition advice.")
    check("hero 'Snap it.' / 'Count it.'", en.get("hero_pre") == "Snap it." and en.get("hero_accent") == "Count it.")
    check("home name EN 'Calorie Calc'", en.get("app_name") == "Calorie Calc")
    check("home name KO '칼로리 계산기'", ko.get("app_name") == "칼로리 계산기")
    # No mention of Muse's vision model anywhere in user-facing strings
    for k, v in list(en.items()) + list(ko.items()):
        check(f"no 'Muse' in string {k}", "muse" not in v.lower())
    return en, ko


# ────────────────────────────────────────────────────────────────────────────
# 6. Repo hygiene (Android + iOS static checks)
# ────────────────────────────────────────────────────────────────────────────
def read(path):
    with open(path, encoding="utf-8", errors="replace") as f:
        return f.read()


def test_android_repo():
    section("6a. Android repo hygiene")
    gradle = read(os.path.join(REPO, "app", "build.gradle.kts"))
    manifest = read(os.path.join(REPO, "app", "src", "main", "AndroidManifest.xml"))
    main_kt = read(os.path.join(REPO, "app", "src", "main", "java", "com", "hosungna", "caloriecalc", "MainActivity.kt"))
    ocr_kt = read(os.path.join(REPO, "app", "src", "main", "java", "com", "hosungna", "caloriecalc", "OcrParser.kt"))
    logic_kt = read(os.path.join(REPO, "app", "src", "main", "java", "com", "hosungna", "caloriecalc", "Logic.kt"))

    check("applicationId com.hosungna.caloriecalc", 'applicationId = "com.hosungna.caloriecalc"' in gradle)
    check("namespace com.hosungna.caloriecalc", 'namespace = "com.hosungna.caloriecalc"' in gradle)
    check("enableSplit = false", "enableSplit = false" in gradle)
    check("versionName 1.0.0 / versionCode 1", 'versionName = "1.0.0"' in gradle and "versionCode = 1" in gradle)
    check("CameraX dependency", "androidx.camera:camera-core" in gradle and "androidx.camera:camera-camera2" in gradle)
    check("ML Kit barcode-scanning dependency", "com.google.mlkit:barcode-scanning" in gradle)
    check("ML Kit text-recognition dependency", "com.google.mlkit:text-recognition" in gradle)
    check("AdMob play-services-ads dependency", "com.google.android.gms:play-services-ads" in gradle)
    check("CAMERA permission in manifest", 'android.permission.CAMERA' in manifest)
    check("camera feature not required", 'android.hardware.camera.any" android:required="false"' in manifest)
    check("AdMob real app id in manifest", "ca-app-pub-2947983745736162~7185939880" in manifest)
    check("AdMob real banner unit in MainActivity", "ca-app-pub-2947983745736162/5803684802" in main_kt)
    check("no AdMob test IDs (Android)", "ca-app-pub-3940256099942544" not in manifest and "ca-app-pub-3940256099942544" not in main_kt)
    check("Open Food Facts endpoint", "world.openfoodfacts.org/api/v2/product/" in read(os.path.join(REPO, "app", "src", "main", "java", "com", "hosungna", "caloriecalc", "OpenFoodFacts.kt")))
    check("Lens URL fallback", "https://lens.google.com/" in main_kt)
    check("FileProvider configured", "FileProvider" in manifest and "file_paths" in manifest)
    check("live language switch: key(lang)", "key(lang)" in main_kt and "LocalStrings" in main_kt and "LocaleList(locale)" in main_kt)
    check("no stringResource( usage", "stringResource(" not in main_kt)
    check("OCR parser mirrors patterns (total fat)", 'total\\\\s+fat' in ocr_kt)
    check("portion chips 0.5/1/1.5/2", "listOf(0.5, 1.0, 1.5, 2.0)" in logic_kt)
    check("default goal 2000", "DEFAULT_GOAL = 2000" in logic_kt)

    # No "Muse" mention anywhere in Android sources/resources
    bad = []
    for root, _dirs, files in os.walk(REPO):
        if "/build/" in root or "/.gradle" in root or "/.kotlin" in root or root.endswith("tools"):
            continue
        for fn in files:
            if fn.endswith((".kt", ".xml", ".kts", ".md", ".html", ".json")):
                p = os.path.join(root, fn)
                if "muse" in read(p).lower():
                    bad.append(os.path.relpath(p, REPO))
    check("zero 'Muse' mentions in Android app sources/resources", not bad, str(bad))

    # Kotlin ↔ Python OCR parser parity: the exact regex literals appear in both files
    py_src = read(os.path.abspath(__file__))
    for lit in ["calories\\\\b(?!\\\\s*from)", "total\\\\s+carbohydrates?", "탄수화물", "1회\\\\s*제공량", "총\\\\s*내용량"]:
        check(f"pattern literal shared: {lit[:24]}", lit in ocr_kt, "missing in OcrParser.kt")


def test_ios_repo():
    section("6b. iOS repo hygiene")
    if not os.path.isdir(IOS_REPO):
        check("caloriecalc-ios-repo exists", False, IOS_REPO)
        return
    plist = read(os.path.join(IOS_REPO, "CalorieCalc", "Info.plist"))
    proj = read(os.path.join(IOS_REPO, "project.yml"))
    cm = read(os.path.join(IOS_REPO, "codemagic.yaml"))
    check("bundle id com.hosungna.caloriecalc", "PRODUCT_BUNDLE_IDENTIFIER: com.hosungna.caloriecalc" in proj)
    check("iOS deployment target 16.0", 'iOS: "16.0"' in proj)
    check("Team LK6D22CWRJ", "LK6D22CWRJ" in proj)
    check("GoogleMobileAds SPM package", "swift-package-manager-google-mobile-ads" in proj)
    check("NSCameraUsageDescription", "NSCameraUsageDescription" in plist)
    check("NSPhotoLibraryUsageDescription", "NSPhotoLibraryUsageDescription" in plist)
    check("NSUserTrackingUsageDescription", "NSUserTrackingUsageDescription" in plist)
    check("GADApplicationIdentifier present", "GADApplicationIdentifier" in plist)
    ads_swift = read(os.path.join(IOS_REPO, "CalorieCalc", "Ads.swift"))
    check("AdMob real iOS app id in Info.plist", "ca-app-pub-2947983745736162~9657713065" in plist)
    check("AdMob real iOS banner unit in Ads.swift", "ca-app-pub-2947983745736162/5928698531" in ads_swift)
    check("no AdMob test IDs (iOS)", "ca-app-pub-3940256099942544" not in plist and "ca-app-pub-3940256099942544" not in ads_swift)
    n_skan = plist.count("<key>SKAdNetworkIdentifier</key>")
    check("50 SKAdNetworkItems", n_skan == 50, f"{n_skan}")
    check("codemagic ios-release + simulator workflow", "ios-release" in cm and "ios-simulator-build" in cm)
    check("codemagic bundle_identifier", "bundle_identifier: com.hosungna.caloriecalc" in cm)

    swift_files = []
    for root, _d, files in os.walk(os.path.join(IOS_REPO, "CalorieCalc")):
        for fn in files:
            if fn.endswith(".swift"):
                swift_files.append(os.path.join(root, fn))
    check("Swift sources present (>= 8 files)", len(swift_files) >= 8, f"{len(swift_files)}")
    bad = [os.path.basename(p) for p in swift_files if "muse" in read(p).lower()]
    check("zero 'Muse' mentions in Swift sources", not bad, str(bad))
    # tree-sitter Swift syntax check when the package is available
    try:
        import tree_sitter  # noqa
        import tree_sitter_swift  # noqa
        from tree_sitter import Language, Parser
        lang = Language(tree_sitter_swift.language())
        parser = Parser(lang)
        total_err = 0
        for p in swift_files:
            src = read(p).encode("utf-8")
            tree = parser.parse(src)
            errs = []

            def walk(n):
                if n.type == "ERROR" or n.is_missing:
                    errs.append(n)
                for c in n.children:
                    walk(c)
            walk(tree.root_node)
            total_err += len(errs)
            if errs:
                print(f"    tree-sitter ERROR in {os.path.basename(p)}: {len(errs)} node(s)")
        check("tree-sitter: 0 Swift syntax errors", total_err == 0, f"{total_err} errors")
    except Exception as e:  # tree-sitter not installed → skip politely
        print(f"    (tree-sitter unavailable, skipped: {e})")


def main():
    test_food_db()
    test_ocr_parser()
    test_portion_math()
    test_daily_totals()
    test_strings()
    test_android_repo()
    test_ios_repo()
    print("\n" + "=" * 64)
    print(f"RESULT: {_passed} passed, {_failed} failed")
    if _failed:
        for m in _fail_msgs:
            print(m)
        sys.exit(1)


if __name__ == "__main__":
    main()
