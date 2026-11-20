"""在 docs/策划案.md 的版本表格末尾插入一行。纯文本插入，不做格式改写。"""
import io
import sys

path = r"D:\Github\workhome\REmusic-Compose\docs\策划案.md"
row = sys.argv[1]

with io.open(path, "r", encoding="utf-8") as f:
    lines = f.readlines()

# 找最后一行以 "| " 开头且含 "v-0.15." 的表格行
last = -1
for i, ln in enumerate(lines):
    if ln.startswith("| ") and "v-0.15." in ln:
        last = i

if last < 0:
    raise SystemExit("没找到版本表格行")

lines.insert(last + 1, row.rstrip("\n") + "\n")

with io.open(path, "w", encoding="utf-8") as f:
    f.writelines(lines)

print("inserted after line", last + 1)
