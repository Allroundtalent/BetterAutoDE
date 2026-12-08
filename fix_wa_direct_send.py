from pathlib import Path
p = Path("app/src/main/java/com/simoneluconi/betterauto/voice/GeminiVoice.kt")
lines = p.read_text(encoding="utf-8").splitlines(keepends=True)
out, i, done = [], 0, False
while i < len(lines):
if "draft = Draft(w, t, wa, resolveWaDigits(context, w))" in lines[i] and not done:
    ind = lines[i][:len(lines[i]) - len(lines[i].lstrip(" "))]
    out.append(lines[i]); i += 1
    while i < len(lines) and "return true" not in lines[i]:
        i += 1
    out.append(f"{ind}confirmSend(context)\n")
    if i < len(lines):
        out.append(lines[i]); i += 1
    done = True
    continue
out.append(lines[i]); i += 1
assert done, "draft line missing"
p.write_text("".join(out), encoding="utf-8")
print("WA_DIRECT_SEND_OK")
