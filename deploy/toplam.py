"""Game 108 — serverga yuklanadigan to'plamni tayyorlaydi.

    python deploy/toplam.py --url https://108.example.uz [--chiqish D:\\game108-server\\game108] [--testsiz]

Natija (repodan tashqarida, standart D:\\game108-server\\game108):
    game108.jar, Dockerfile, yangila.sh, zaxira.sh, sozlamalar.env
Keyin papkani hostga /root/game108 qilib ko'chiring va hostda:  bash /root/game108/yangila.sh

sozlamalar.env faqat YO'Q bo'lsa yaratiladi (DB paroli tasodifiy, bot tokeni sozlamalar-lokal.properties
dan olinadi). Bor bo'lsa — saqlanadi, faqat --url berilgan bo'lsa PUBLIC_URL yangilanadi.
Maxfiy qiymatlar ekranga chiqarilmaydi.
"""
import argparse
import os
import secrets
import shutil
import string
import subprocess
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
DEPLOY = REPO / "deploy"
JAVA_HOME = r"C:\Program Files\Android\Android Studio\jbr"


def lokal_token():
    p = REPO / "sozlamalar-lokal.properties"
    if not p.exists():
        return ""
    for line in p.read_text(encoding="utf-8").splitlines():
        if line.strip().startswith("telegram.bot-token="):
            return line.split("=", 1)[1].strip()
    return ""


def env_yoz(fayl: Path, url: str | None):
    if fayl.exists():
        lines = fayl.read_text(encoding="utf-8").splitlines()
        if url:
            lines = [f"PUBLIC_URL={url}" if l.startswith("PUBLIC_URL=") else l for l in lines]
            if not any(l.startswith("PUBLIC_URL=") for l in lines):
                lines.append(f"PUBLIC_URL={url}")
            fayl.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
        print(f"  sozlamalar.env saqlandi (bor edi){' — PUBLIC_URL yangilandi' if url else ''}")
        return
    parol = "".join(secrets.choice(string.ascii_letters + string.digits) for _ in range(32))
    token = lokal_token()
    namuna = (DEPLOY / "sozlamalar.env.namuna").read_text(encoding="utf-8").splitlines()
    out = []
    for l in namuna:
        if l.startswith("DB_PASSWORD="):
            l = f"DB_PASSWORD={parol}"
        elif l.startswith("PUBLIC_URL=") and url:
            l = f"PUBLIC_URL={url}"
        elif l.startswith("TELEGRAM_BOT_TOKEN=") and token:
            l = f"TELEGRAM_BOT_TOKEN={token}"
        out.append(l)
    fayl.write_text("\n".join(out) + "\n", encoding="utf-8", newline="\n")
    print("  sozlamalar.env yaratildi: DB paroli tasodifiy"
          + (", bot tokeni lokal sozlamalardan" if token else ", TELEGRAM_BOT_TOKEN bo'sh — o'zingiz yozing"))
    if not url:
        print("  DIQQAT: PUBLIC_URL namunadagicha — --url bilan qayta ishga tushiring yoki faylda tuzating")


def main():
    try:
        sys.stdout.reconfigure(encoding="utf-8")  # Windows konsoli (cp1251) → / ✓ belgilarida yiqilmasin
    except Exception:
        pass
    ap = argparse.ArgumentParser()
    ap.add_argument("--url", help="saytning tashqi https manzili, masalan https://108.example.uz")
    ap.add_argument("--chiqish", default=r"D:\game108-server\game108")
    ap.add_argument("--testsiz", action="store_true", help="testlarni o'tkazib yuborish")
    a = ap.parse_args()
    if a.url and not a.url.startswith("https://"):
        sys.exit("--url https:// bilan boshlanishi kerak (Telegram Mini App faqat https'da ishlaydi)")
    url = a.url.rstrip("/") if a.url else None

    print("→ jar yig'ilmoqda")
    env = dict(os.environ)
    if Path(JAVA_HOME).exists():
        env["JAVA_HOME"] = JAVA_HOME
    mvnw = str(REPO / ("mvnw.cmd" if os.name == "nt" else "mvnw"))
    cmd = [mvnw, "-q", "clean", "package"] + (["-DskipTests"] if a.testsiz else [])
    subprocess.run(cmd, cwd=REPO, env=env, check=True, shell=(os.name == "nt"))
    jars = [j for j in (REPO / "target").glob("Game108-*.jar") if not j.name.endswith("-plain.jar")]
    if len(jars) != 1:
        sys.exit(f"jar topilmadi yoki bir nechta: {jars}")

    out = Path(a.chiqish)
    out.mkdir(parents=True, exist_ok=True)
    shutil.copy2(jars[0], out / "game108.jar")
    shutil.copy2(DEPLOY / "Dockerfile", out / "Dockerfile")
    for sh in ("yangila.sh", "zaxira.sh"):
        # hostda bash ishlatadi — qator oxirlari faqat LF
        txt = (DEPLOY / sh).read_text(encoding="utf-8").replace("\r\n", "\n")
        (out / sh).write_text(txt, encoding="utf-8", newline="\n")
    env_yoz(out / "sozlamalar.env", url)

    mb = (out / "game108.jar").stat().st_size / 1e6
    print(f"✓ Tayyor: {out}  (game108.jar {mb:.1f} MB)")
    print("  Hostga /root/game108 qilib ko'chiring, keyin:  bash /root/game108/yangila.sh")


if __name__ == "__main__":
    main()
