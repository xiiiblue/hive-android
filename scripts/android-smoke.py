#!/usr/bin/env python3
"""Run against a dedicated Android emulator with a fresh HiveMobile QA install."""

import argparse
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--serial", required=True)
args = parser.parse_args()
if not re.fullmatch(r"emulator-\d+", args.serial):
    parser.error("Select an emulator, for example emulator-5554.")
adb = os.environ.get("ADB", "adb")
package = "io.github.xiiiblue.hivemobile.qa"
base = "http://localhost:18765"


def command(*parts):
    return subprocess.check_output([adb, "-s", args.serial, *parts], text=True).strip()


def screen():
    command("shell", "uiautomator", "dump", "/sdcard/hivemobile-smoke.xml")
    return ET.fromstring(command("shell", "cat", "/sdcard/hivemobile-smoke.xml"))


def wait_for(text, index=0, partial=False, view_class=None):
    start = time.monotonic()
    while time.monotonic() - start < 18:
        root = screen()
        matches = []
        for node in root.iter("node"):
            if view_class is not None and node.get("class") != view_class:
                continue
            labels = [node.get("text", ""), node.get("content-desc", "")]
            if any(text in label if partial else text == label for label in labels):
                matches.append(node)
        if len(matches) > index:
            return matches[index]
    shown = [node.get("text") for node in root.iter("node") if node.get("text")]
    raise AssertionError(f"{text!r} was missing. Visible text: {shown!r}")


def tap(text, index=0, partial=False, view_class=None):
    node = wait_for(text, index, partial, view_class)
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    command("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))


def add(name, address):
    tap("添加环境")
    tap("环境名称", view_class="android.widget.EditText")
    command("shell", "input", "text", name)
    tap("工作台地址", view_class="android.widget.EditText")
    command("shell", "input", "text", address)
    tap("保存并连接")


def assert_workbench_has_no_environment_bar():
    nodes = screen().iter("node")
    assert not any(
        node.get("text") == "切换环境" or node.get("text", "").startswith("服务器 ·")
        for node in nodes
    ), "The environment controls are visible on the workbench"


def environment_sheet():
    command(
        "shell", "am", "start", "-a", "io.github.xiiiblue.hivemobile.SWITCH_ENVIRONMENT",
        "-n", f"{package}/io.github.xiiiblue.hivemobile.MainActivity",
    )
    wait_for("切换环境")


def manage_environments():
    environment_sheet()
    tap("管理服务器")
    wait_for("环境管理")


def restart():
    command("shell", "am", "force-stop", package)
    command("shell", "am", "start", "-n", f"{package}/io.github.xiiiblue.hivemobile.MainActivity")


restart()
add("Alpha", base + "/alpha")
wait_for("Session none")
assert_workbench_has_no_environment_bar()
tap("Personal")
wait_for("Personal alpha")
assert_workbench_has_no_environment_bar()
tap("Chat")
wait_for("Site alpha")
assert_workbench_has_no_environment_bar()
tap("Sign in alpha")
wait_for("Session alpha")
manage_environments()
add("Beta", base + "/beta/m/")
wait_for("Session none")
tap("Sign in beta")
wait_for("Session beta")
environment_sheet()
tap("Alpha")
wait_for("Session alpha")
assert_workbench_has_no_environment_bar()
restart()
wait_for("Session alpha")
tap("Download sample")
wait_for("hive-mobile-sample", partial=True)
tap("SAVE")
wait_for("Session alpha")
output = command("shell", "find", "/sdcard/Download", "-maxdepth", "1", "-name", "hive-mobile-sample*.txt")
assert output, "The system file picker did not save the file"
saved = subprocess.check_output([adb, "-s", args.serial, "exec-out", "cat", output.splitlines()[-1]])
assert saved == b"HiveMobile sample\n"
manage_environments()
tap("Alpha的更多操作")
tap("编辑环境")
tap("工作台地址", view_class="android.widget.EditText")
command("shell", "input", "keyevent", "KEYCODE_MOVE_END")
for _ in range(len(base + "/alpha/m/")):
    command("shell", "input", "keyevent", "KEYCODE_DEL")
command("shell", "input", "text", base + "/gamma")
tap("保存并连接")
wait_for("Site gamma")
wait_for("Session none")
manage_environments()
add("Unavailable", base + "/missing")
wait_for("工作台返回HTTP 404")
tap("更换服务器")
tap("Alpha")
wait_for("Site gamma")
assert_workbench_has_no_environment_bar()
manage_environments()
tap("Unavailable的更多操作")
tap("移除环境")
wait_for("移除Unavailable？")
tap("移除")
wait_for("环境管理")
assert not any(
    node.get("text") == "Unavailable" for node in screen().iter("node")
), "The removed environment is still listed"
tap("返回工作台")
wait_for("Site gamma")
print("Passed: environment management, launcher shortcut, connection recovery, session isolation and file download.")
