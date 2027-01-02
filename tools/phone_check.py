"""Smoke check on a fresh, empty CI emulator. Synthetic import only."""
import os
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

folder = Path("phone-check")
folder.mkdir(exist_ok=True)
package = "io.github.liuminxin45.worddrill.stable"
component = package + "/com.worddrill.app.ui.MainActivity"


def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], timeout=25)


def screen(label):
    (folder / (label + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))


def lookup(text, retries=4):
    for _ in range(retries):
        time.sleep(.45)
        adb("shell", "uiautomator", "dump", "/sdcard/check.xml")
        items = ET.fromstring(adb("exec-out", "cat", "/sdcard/check.xml"))
        labels = [n.get("text", "") for n in items.iter("node")]
        if any("Launcher isn" in v or "System UI isn" in v for v in labels) and "Wait" in labels:
            wait = next(n for n in items.iter("node") if n.get("text") == "Wait")
            x1, y1, x2, y2 = map(int, re.findall(r'\d+', wait.get("bounds")))
            adb("shell", "input", "tap", (x1+x2)//2, (y1+y2)//2)
            time.sleep(1)
            continue
        found = [node for node in items.iter("node") if text in node.get("text", "")]
        if found:
            found.sort(key=lambda n: len(n.get("text", "")))
            return [int(n) for n in re.findall(r'\d+', found[0].get("bounds"))]
    print("Visible text:", [node.get("text") for node in items.iter("node") if node.get("text")])
    raise AssertionError("Not visible: " + text)


def cached_tap(text):
    items = ET.fromstring(adb("exec-out", "cat", "/sdcard/check.xml"))
    matches = [n for n in items.iter("node") if text in n.get("text", "")]
    assert matches, text
    matches.sort(key=lambda n: len(n.get("text", "")))
    x1,y1,x2,y2 = map(int, re.findall(r'\d+', matches[0].get("bounds")))
    adb("shell", "input", "tap", (x1+x2)//2, (y1+y2)//2)


def tap(text):
    x1, y1, x2, y2 = lookup(text)
    adb("shell", "input", "tap", (x1+x2)//2, (y1+y2)//2)


try:
    adb("shell", "am", "start", "-W", "-n", component)
    if os.environ.get("WORDDRILL_SUMMARY_URL"):
        lookup("每日学习汇总", 8)
        lookup("同意并开启")
        screen("00-consent")
        cached_tap("仅本机")
    lookup("四川专升本", 7)
    screen("01-home")
    tap("30天")
    tap("24时")
    tap("设置")
    lookup("昨日本机暂无记录")
    lookup("导入 TXT")
    lookup("专升本进阶")
    lookup("3920 词")
    lookup("4500 词")
    xml = adb("exec-out", "cat", "/sdcard/check.xml").decode()
    assert "搭配与易漏词" not in xml and "基础自查" not in xml
    screen("02-settings")
    adb("shell", "input", "swipe", 450, 1670, 450, 290, 300)
    if os.environ.get("WORDDRILL_SUMMARY_URL"):
        def summary_switch():
            # Compose Switch may expose stateDescription instead of an Android Switch class.
            _, y, _, v = lookup("每日学习汇总")
            items = ET.fromstring(adb("exec-out", "cat", "/sdcard/check.xml"))
            nodes = list(items.iter("node"))
            labels = [n.get("text", "") for n in nodes]
            assert not any(x in l for l in labels for x in (
                "设备代号", "仅上传汇总", "逐题记录保留在本机", "立即同步",
                "已开启", "未开启", "等待首份汇总", "含重复练习",
            )), labels
            assert "同意并开启" not in labels and "学习数据备份" in labels, labels
            return 741,(y+v)//2
        off = summary_switch()
        screen("02b-summary-off")
        adb("shell","input","tap",*off)
        tap("同意并开启")
        time.sleep(1)
        on = summary_switch()
        assert abs(on[1]-off[1]) < 10, (on,off)
        screen("02c-summary-on")
        adb("shell","input","tap",*on)
        time.sleep(.6)
        off2 = summary_switch()
        # A disabled switch must ask again before it can transmit, not toggle silently.
        adb("shell","input","tap",*off2)
        lookup("同意并开启")
        cached_tap("仅本机")
        summary_switch()
    adb("shell", "input", "swipe", 450, 1670, 450, 290, 300)
    lookup("检查更新")
    screen("02e-updates")

    adb("shell", "input", "swipe", 450, 280, 450, 1700, 280)
    adb("shell", "input", "swipe", 450, 280, 450, 1700, 280)
    tap("完成")
    tap("1000")
    tap("英译汉")
    lookup("开启勿扰？")
    screen("02d-quiet")
    cached_tap("直接开始")
    lookup("不认识")
    lookup("1000")
    # The entire default book must be available without any speech service.
    def verify_recording():
        xml = adb("exec-out", "cat", "/sdcard/check.xml").decode()
        assert not any(t in xml for t in ("暂无真人录音", "录音不可用", "录音播放失败")), xml[:160]
    verify_recording()
    screen("03-quiz")
    time.sleep(10.5)
    lookup("超时")
    lookup("下一题")
    screen("04-answer")
    tap("下一题")
    lookup("2 / 1000")  # An incorrect answer must not silently grow the requested round.
    verify_recording()
    adb("shell","input","keyevent",4)
    lookup("继续练习")
    screen("04b-leave")
    tap("继续练习")
    tap("退出")
    tap("确认退出")
    lookup("速刷单词")
    lookup("答错 1 词")
    screen("04c-wrong")
    tap("错题专项")
    tap("英译汉")
    tap("直接开始")
    lookup("1 / 1")
    screen("04d-only-wrong")
    adb("shell","input","keyevent",4)
    tap("确认退出")
    lookup("速刷单词")
    # Force the same long word that originally wrapped on the user's device.
    sample = "encouragement | n. | 鼓励"
    adb("shell", "am start -W -n " + component + " -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT " + shlex.quote(sample))
    time.sleep(2)
    adb("shell", "input", "swipe", 480, 1590, 480, 440, 250)
    tap("保存并使用")
    lookup("速刷单词")
    time.sleep(3)
    tap("全部")
    tap("闪卡快刷")
    tap("直接开始")
    bounds = lookup("encouragement")
    print("encouragement bounds:", bounds)
    assert bounds[3]-bounds[1] < 162 and 0 < bounds[0] < bounds[2] < 900
    verify_recording()
    screen("05-encouragement")
    cached_tap("重听")
    time.sleep(.18)
    audio = adb("shell", "dumpsys", "audio").decode(errors="replace")
    uid = re.search(r'uid:(\d+)', adb("shell", "pm", "list", "packages", "-U", package).decode()).group(1)
    lines = [line for line in audio.splitlines() if uid in line or 'state:started' in line]
    (folder / "playback.txt").write_text("\n".join(lines))
    cached_tap("翻面")
    lookup("鼓励")
    screen("06-flipped")
    cached_tap("记得")
    lookup("本次完成")
    tap("回到首页")
    lookup("已刷 1 轮")
    screen("07-round")
    tap("设置")
    lookup("累计已刷 2 个单词")
    old = int(os.environ["NEXT_CODE"]) - 1
    assert "versionCode=" + str(old) + " " in adb("shell", "dumpsys", "package", package).decode()
    assert b"Success" in adb("install", "-r", "candidate.apk")
    assert "versionCode=" + str(old + 1) + " " in adb("shell", "dumpsys", "package", package).decode()
    adb("shell", "am", "start", "-W", "-n", component)
    lookup("已刷 1 轮", 9)
    tap("设置")
    lookup("累计已刷 2 个单词")
    screen("07b-after-update")
    print("Upgrade kept imported deck, round, consent and answer history", old, old + 1)
    tap("重置轮次")
    lookup("确认重置")
    screen("08-reset")
    tap("取消")
    lookup("已刷 1 轮")
    tap("重置轮次")
    tap("确认重置")
    lookup("已刷 0 轮")
    lookup("累计已刷 2 个单词")
    # Even when the only word is missed, both retries must happen before
    # completion. An answer on the front briefly reveals the Chinese meaning.
    tap("完成")
    tap("闪卡快刷")
    tap("直接开始")
    lookup("encouragement")
    cached_tap("忘了")
    time.sleep(.55)
    screen("08b-feedback")
    lookup("错题回练", 6)
    cached_tap("记得")
    time.sleep(2.4)
    lookup("错题回练")
    cached_tap("记得")
    lookup("本次完成")
    lookup("作答 3 次")
    screen("08c-only-word")
    tap("回到首页")
    lookup("已刷 1 轮")
    tap("设置")
    lookup("累计已刷 5 个单词")
    tap("专升本进阶")
    tap("完成")
    lookup("专升本进阶")
    tap("闪卡快刷")
    tap("直接开始")
    lookup("重听")
    verify_recording()
    screen("09-extra")
    time.sleep(10.5)
    lookup("超时")
    lookup("下一题")
    screen("10-timeout")
    # Timeout on base #1. Verify the actual same word returns after 10 and 20
    # intervening answers and that the base counter does not count those retries.
    def labels():
        tree = ET.fromstring(adb("exec-out", "cat", "/sdcard/check.xml"))
        return [n.get("text","") for n in tree.iter("node") if n.get("text")]
    word = next(s for s in labels() if re.match(r"^[A-Za-z]",s) and not re.search(r"[一-鿿]", s))
    cached_tap("下一题")
    def remember_range(first, stop):
        for i in range(first, stop):
            # Wait for the exact base position; do not advance a stale card.
            lookup("记得")
            shown = labels()
            assert any(x.startswith(f"{i} / ") for x in shown), shown
            assert "错题回练" not in shown, shown
            cached_tap("记得")
    remember_range(2, 12)
    lookup("错题回练")
    assert word in labels(), labels()
    screen("11-first-repeat")
    cached_tap("记得")
    remember_range(12, 32)
    lookup("错题回练")
    assert word in labels(), labels()
    screen("12-second-repeat")
    cached_tap("记得")
    lookup("32 / ")
    cached_tap("退出")
    tap("确认退出")
    lookup("速刷单词")
    lookup("答错 0 词")
    screen("13-passed")
    print("Screen checks passed: timeout, 10/20 recall and two successes")
except Exception:
    screen("error")
    print(adb("logcat", "-d", "-t", "90", "AndroidRuntime:E", "MediaPlayer:E", "*:S").decode(errors="replace")[-2500:])
    raise
