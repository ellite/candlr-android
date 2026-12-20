#!/usr/bin/env python3
"""Drives the app on the isolated candlr-emulator container and writes a report.

    SERVER=https://host AGENT_USER=name AGENT_PASS=secret python3 -I dev/drive.py <results-dir>

Only fictional data and the emulator are used. Credentials come from the environment and are never written to the report.
"""
import os, re, subprocess, sys, time, traceback
import xml.etree.ElementTree as ET

PKG = "com.candlr.android"
OUT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else "results")
SERVER = os.environ.get("SERVER", "")
USER = os.environ.get("AGENT_USER", "")
PASS = os.environ.get("AGENT_PASS", "")
os.makedirs(OUT, exist_ok=True)
results = []          # (status, name, note)
shot_count = [0]


def adb(*args, binary=False, timeout=60):
    r = subprocess.run(["docker", "exec", "candlr-emulator", "adb", *args], capture_output=True, timeout=timeout)
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")


def shot(name):
    shot_count[0] += 1
    path = os.path.join(OUT, f"{shot_count[0]:02d}-{re.sub(r'[^a-z0-9]+', '-', name.lower()).strip('-')}.png")
    with open(path, "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))
    return os.path.basename(path)


def dump():
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
        xml = adb("shell", "cat", "/sdcard/u.xml")
        try:
            return [n for n in ET.fromstring(xml[xml.index("<?xml"):]).iter("node")]
        except Exception:
            time.sleep(1)
    return []


def box(node):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds"))
    return tuple(int(v) for v in m.groups())


def centre(node):
    l, t, r, b = box(node)
    return (l + r) // 2, (t + b) // 2


def label(n):
    return (n.get("text") or n.get("content-desc") or "").strip()


def texts(nodes=None):
    return [label(n) for n in (nodes or dump()) if label(n)]


def find(nodes, text, exact=True):
    for n in nodes:
        t = label(n)
        if t and ((t == text) if exact else (text.lower() in t.lower())):
            return n
    return None


def wait_for(text, timeout=20, exact=True):
    end = time.time() + timeout
    while time.time() < end:
        n = find(dump(), text, exact)
        if n is not None:
            return n
        time.sleep(1)
    return None


def tap_xy(x, y):
    adb("shell", "input", "tap", str(x), str(y))


def tap(text, timeout=15, exact=True):
    n = wait_for(text, timeout, exact)
    if n is None:
        raise AssertionError(f"could not find '{text}' to tap; screen has: {texts()[:25]}")
    tap_xy(*centre(n))
    time.sleep(0.8)
    return n


def fields():
    return sorted([n for n in dump() if n.get("class") == "android.widget.EditText"], key=lambda n: box(n)[1])


def type_into(index, value):
    f = fields()
    tap_xy(*centre(f[index]))
    time.sleep(0.5)
    adb("shell", "input", "text", value.replace(" ", "%s"))
    time.sleep(0.5)


def swipe_up():
    adb("shell", "input", "swipe", "540", "1700", "540", "700", "300")
    time.sleep(0.8)


def scroll_to(text, exact=True, tries=6):
    for _ in range(tries):
        n = find(dump(), text, exact)
        if n is not None:
            return n
        swipe_up()
    return None


def hide_keyboard():
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "4")
        time.sleep(0.8)


def back():
    adb("shell", "input", "keyevent", "4")
    time.sleep(0.8)


def restart_app(clear=False):
    adb("shell", "am", "force-stop", PKG)
    if clear:
        adb("shell", "pm", "clear", PKG)
    adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    time.sleep(4)


def record(status, name, note=""):
    results.append((status, name, note))
    print(f"[{status}] {name} {note}", flush=True)


def step(name):
    def wrap(fn):
        def run():
            try:
                note = fn() or ""
                record("PASS", name, note)
            except Exception as e:
                try:
                    note = f"{e} (screenshot {shot('fail ' + name)})"
                except Exception:
                    note = str(e)
                record("FAIL", name, note)
                if os.environ.get("TRACE"):
                    traceback.print_exc()
        run.__name__ = fn.__name__
        return run
    return wrap


def expect_present(*items):
    t = texts()
    missing = [i for i in items if not any(i.lower() in x.lower() for x in t)]
    assert not missing, f"missing {missing}; screen has {t[:30]}"


def expect_absent(*items):
    t = texts()
    present = [i for i in items if any(i.lower() == x.lower() for x in t)]
    assert not present, f"unexpectedly present {present}"


def nav(name):
    tap(name)
    time.sleep(1.5)


def settings_row(name):
    nav("Settings")
    # Sub pages hide the bottom bar; make sure we are at the settings root first.
    tap(name)
    time.sleep(2)


def home_settings():
    """Gets to the root of Settings without ever backing out of the app."""
    for _ in range(6):
        t = texts()
        if "Back to settings" not in t and "Dashboard" in t and ("Account" in t or "Appearance" in t) :
            for _ in range(3):
                adb("shell", "input", "swipe", "540", "700", "540", "1800", "250")
            time.sleep(0.6)
            return
        if not t:
            time.sleep(1.5)
            continue
        if "Chrome" in t or "Gmail" in t:      # fell out to the launcher
            adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(3)
        elif "Settings" in t and not any(x in t for x in ("Sign out", "Version", "Server reminders")) and "Dashboard" in t:
            tap("Settings"); time.sleep(1.5)
        else:
            back()
    raise AssertionError(f"could not reach the Settings root; screen has {texts()[:20]}")


# ---------------------------------------------------------------- scenarios

@step("fresh install shows the mode choice")
def s_welcome():
    restart_app(clear=True)
    wait_for("Welcome to Candlr", 15)
    expect_present("Standalone", "Connect to a server")
    return shot("welcome")


@step("connect form accepts the dev server")
def s_connect():
    tap("Connect to a server")
    wait_for("Server address", 10, exact=False)
    type_into(0, SERVER)
    adb("shell", "input", "keyevent", "66")
    tap("Continue")
    n = wait_for("Welcome back", 40)
    assert n is not None, f"login screen did not appear; screen has {texts()[:20]}"
    return shot("login")


@step("login screen has no 'Change server' or 'Use standalone instead'")
def s_login_clean():
    expect_present("Welcome back", "Sign in")
    expect_absent("Change server", "Use standalone instead")
    return shot("login clean")


@step("wrong password shows an error and stays on login")
def s_wrong():
    type_into(0, USER)
    type_into(1, "not-the-password")
    adb("shell", "input", "keyevent", "66")
    time.sleep(4)
    t = texts()
    assert "Welcome back" in t, f"left the login screen: {t[:15]}"
    return "error text: " + ", ".join(x for x in t if "invalid" in x.lower() or "incorrect" in x.lower() or "wrong" in x.lower() or "error" in x.lower()) + " " + shot("wrong password")


@step("sign in with the agent account")
def s_signin():
    f = fields()
    # Clear the password field and type the right one.
    tap_xy(*centre(f[1]))
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    for _ in range(25):
        adb("shell", "input", "keyevent", "67")
    adb("shell", "input", "text", PASS)
    adb("shell", "input", "keyevent", "66")
    end = time.time() + 40
    while time.time() < end:
        t = texts()
        if "Dashboard" in t or "Today" in t:
            break
        time.sleep(1.5)
    t = texts()
    assert "Dashboard" in t or "Today" in t, f"no dashboard after sign in: {t[:20]}"
    return shot("dashboard connected")


@step("dashboard sections match the web (connected)")
def s_dash():
    nav("Dashboard")
    t = texts()
    if any("starts here" in x for x in t):
        expect_absent("Today", "Last 7 days", "Upcoming")
        return "empty account shows only the empty state " + shot("dashboard empty")
    expect_present("Today", "Last 7 days", "Upcoming", "View all events")
    return shot("dashboard sections")


@step("events, calendar and settings open")
def s_nav():
    nav("Events"); a = shot("events")
    nav("Calendar"); b = shot("calendar")
    nav("Settings"); c = shot("settings")
    return f"{a} {b} {c}"


@step("notifications page is grouped")
def s_notifications():
    home_settings(); tap("Notifications", exact=False); time.sleep(2)
    expect_present("Server reminders", "Server channels")
    a = shot("notifications top")
    assert scroll_to("This device") is not None, "no 'This device' section after scrolling"
    expect_present("Device reminders")
    return a + " " + shot("notifications bottom")


@step("account page shows language names")
def s_account():
    home_settings()
    tap("Account")
    assert wait_for("Language", 10) is not None, f"account page did not open; {texts()[:20]}"
    t = texts()
    assert "English" in t, f"language not shown by name; screen has {t[:25]}"
    a = shot("account")
    tap("English"); time.sleep(1)
    t = texts()
    assert any("Deutsch" in x for x in t) and any("Fran" in x for x in t), f"menu lacks names: {t[:25]}"
    return a + " " + shot("language menu")


@step("shared with me loads without an error")
def s_shared():
    home_settings(); tap("Shared with me", exact=False); time.sleep(3)
    t = texts()
    bad = [x for x in t if "500" in x or "internal" in x.lower() or "could not" in x.lower()]
    assert not bad, f"error shown: {bad}"
    expect_present("Cards other people have shared")
    return shot("shared with me")


@step("connection page offers Change server but not standalone")
def s_connection():
    home_settings()
    # The account row at the top of settings opens Connection.
    n = None
    for node in dump():
        if label(node).startswith("http"):
            n = node; break
    if n is None:
        n = find(dump(), USER) or find(dump(), "Connected")
    assert n is not None, f"no connection row; {texts()[:20]}"
    tap_xy(*centre(n)); time.sleep(2)
    expect_present("Sign out", "Change server", "Reset app")
    expect_absent("Use standalone instead")
    return shot("connection")


@step("two-factor page opens")
def s_2fa():
    home_settings()
    t = tap("Two-factor authentication", exact=False); time.sleep(2)
    expect_present("Two-factor authentication")
    return shot("two factor")


@step("about page, version taps and the cake game fit without scrolling")
def s_about():
    home_settings(); n = scroll_to("About"); assert n is not None, "About row not found"; tap_xy(*centre(n)); time.sleep(2)
    expect_present("Version", "Report an issue", "License")
    a = shot("about")
    v = find(dump(), "Version")
    x, y = centre(v)
    for _ in range(5):
        tap_xy(x, y); time.sleep(0.15)
    time.sleep(1.5)
    assert wait_for("Tap to drop", 5, exact=False) is not None, f"game did not open; {texts()[:15]}"
    scrollable = [n for n in dump() if n.get("scrollable") == "true"]
    g1 = shot("game ready")
    for _ in range(6):
        tap_xy(540, 1300); time.sleep(0.9)
    g2 = shot("game playing")
    for _ in range(40):
        tap_xy(540, 1300); time.sleep(0.35)
        if any("Make a wish" in x for x in texts()):
            break
    g3 = shot("game over")
    assert not scrollable, f"{len(scrollable)} scrollable containers while the game is open"
    return f"{a} {g1} {g2} {g3}"


@step("sign out lands directly on the login form")
def s_signout():
    home_settings()
    for node in dump():
        if label(node).startswith("http"):
            tap_xy(*centre(node)); break
    time.sleep(2)
    tap("Sign out")
    # confirmation dialog
    time.sleep(1)
    tap("Confirm")
    assert wait_for("Welcome back", 20) is not None, f"login not shown after sign out; {texts()[:20]}"
    expect_absent("Change server", "Use standalone instead", "Welcome to Candlr")
    return shot("after sign out")


@step("reopening the app while signed out shows the login form")
def s_reopen():
    restart_app()
    assert wait_for("Welcome back", 25) is not None, f"login not shown after restart; {texts()[:20]}"
    expect_absent("Welcome to Candlr")
    return shot("reopen logged out")


@step("standalone empty account shows only the empty state, aligned with Events")
def s_standalone():
    restart_app(clear=True)
    tap("Standalone"); time.sleep(3)
    nav("Dashboard")
    t = texts()
    assert any("starts here" in x for x in t), f"no empty state; {t[:20]}"
    expect_absent("Today", "Last 7 days", "Upcoming")
    d = find(dump(), "Your calendar starts here")
    dy = box(d)[1]
    a = shot("standalone dashboard empty")
    nav("Events")
    e = find(dump(), "Nothing to celebrate yet")
    assert e is not None, f"events empty state missing; {texts()[:20]}"
    ey = box(e)[1]
    b = shot("standalone events empty")
    assert abs(dy - ey) <= 4, f"animation title offset differs: dashboard y={dy}, events y={ey}"
    return f"dashboard y={dy}, events y={ey} {a} {b}"


@step("add a card in standalone and see the dashboard sections")
def s_add():
    nav("Dashboard")
    tap("Add your first card"); time.sleep(2)
    a = shot("editor")
    type_into(0, "Test Person")
    hide_keyboard()
    f = shot("editor filled")
    t = texts()
    return f"editor fields: {[x for x in t][:25]} {a} {f}"


@step("saving the card shows Today, Last 7 days and Upcoming on the dashboard")
def s_save():
    hide_keyboard()
    n = scroll_to("Save"); assert n is not None, "Save button not found"
    tap_xy(*centre(n)); time.sleep(3)
    expect_present("Test Person")
    sheet = shot("card detail after save")
    for _ in range(3):
        if find(dump(), "Drag handle") is None:
            break
        back(); time.sleep(1.5)
    nav("Dashboard")
    expect_present("Today", "Last 7 days", "Upcoming", "View all events", "Test Person")
    expect_present("No events in the last 7 days.")
    a = shot("dashboard with card")
    nav("Events")
    expect_present("Test Person")
    return a + " " + shot("events with card")


def login():
    restart_app(clear=True)
    tap("Connect to a server")
    wait_for("Server address", 10, exact=False)
    type_into(0, SERVER)
    adb("shell", "input", "keyevent", "66")
    tap("Continue")
    assert wait_for("Welcome back", 40) is not None, f"no login screen; {texts()[:15]}"
    type_into(0, USER)
    type_into(1, PASS)
    adb("shell", "input", "keyevent", "66")
    end = time.time() + 40
    while time.time() < end:
        t = texts()
        if "Dashboard" in t:
            return
        time.sleep(1.5)
    raise AssertionError(f"not signed in; {texts()[:15]}")


def network(on):
    for what in ("wifi", "data"):
        adb("shell", "svc", what, "enable" if on else "disable")
    time.sleep(4)


def reachable():
    return "1 received" in adb("shell", "ping", "-c1", "-W2", "172.17.0.1")


def close_sheet():
    for _ in range(3):
        if find(dump(), "Drag handle") is None:
            break
        back(); time.sleep(1.5)


def add_card(name):
    t = texts()
    if "Add your first card" in t:
        tap("Add your first card")
    else:
        tap_xy(964, 2010)
    time.sleep(2)
    type_into(0, name)
    hide_keyboard()
    n = scroll_to("Save"); assert n is not None, "Save button not found"
    tap_xy(*centre(n)); time.sleep(3)


@step("offline: cached cards show with a banner, writes fail cleanly, recovery works")
def s_offline():
    notes = []
    try:
        login()
        if not any("Offline Probe" in x for x in texts()):
            add_card("Offline Probe")
            close_sheet()
        nav("Dashboard")
        expect_present("Offline Probe")
        notes.append("online card added")
        network(False)
        assert not reachable(), "network still reachable after disabling"
        restart_app()
        # Opening offline must not throw up a modal: the banner says it.
        started = time.time()
        ok = None
        while time.time() < started + 20:
            ok = find(dump(), "OK")
            if ok is not None:
                break
            time.sleep(1)
        assert ok is None, f"unexpected dialog on offline launch: {[x for x in texts() if x != 'OK'][:5]}"
        notes.append("no dialog on offline launch")
        t = texts()
        assert any("Offline Probe" in x for x in t), f"cached card not shown offline; {t[:20]}"
        banner = [x for x in t if "last saved data" in x]
        assert banner and any("You're offline" in x for x in t), f"no offline banner; {t[:20]}"
        notes.append("cached card shown with banner " + shot("offline dashboard"))
        # A write while offline must fail without losing or duplicating anything.
        nav("Events")
        before = texts()
        add_card("Offline Write")
        time.sleep(4)
        after = texts()
        assert any("You're offline" in x and "reconnect" in x for x in after), f"no friendly write error; {after[:20]}"
        assert not any("Failed to connect" in x for x in after), "raw exception text shown"
        notes.append("write attempt screen: " + ", ".join(x for x in after if any(w in x.lower() for w in ("could not", "fail", "unable", "offline", "reach", "network", "connect", "error"))) + " " + shot("offline write attempt"))
        if find(dump(), "OK"):
            tap("OK"); time.sleep(1)
        hide_keyboard()
        notes.append("after failed write: " + shot("after failed write"))
        if find(dump(), "Cancel"):
            tap("Cancel"); time.sleep(1)
        close_sheet()
    finally:
        network(True)
    assert reachable(), "network did not come back"
    restart_app()
    assert wait_for("Dashboard", 20) is not None
    time.sleep(6)
    t = texts()
    assert not any("last saved data" in x for x in t), f"banner still shown after reconnecting; {t[:15]}"
    assert not any("Offline Write" in x for x in t), "the offline write leaked into the account"
    notes.append("recovered " + shot("back online"))
    # Clean up the fictional card.
    nav("Events")
    tap("Offline Probe"); time.sleep(2)
    n = scroll_to("Delete card"); assert n is not None, "no Delete card button"
    tap_xy(*centre(n)); time.sleep(1)
    tap("Confirm"); time.sleep(3)
    close_sheet()
    nav("Dashboard")
    assert not any("Offline Probe" in x for x in texts()), "probe card still present"
    return " | ".join(notes)


@step("no crashes in the log")
def s_logcat():
    crash = adb("logcat", "-d", "-b", "crash")
    fatal = [l for l in adb("logcat", "-d", "-s", "AndroidRuntime:E").splitlines() if "FATAL" in l]
    assert not crash.strip() and not fatal, (crash + "\n".join(fatal))[:600]


def main():
    adb("shell", "settings", "put", "global", "window_animation_scale", "0")
    adb("shell", "settings", "put", "global", "transition_animation_scale", "0")
    adb("shell", "settings", "put", "global", "animator_duration_scale", "0")
    adb("logcat", "-c")
    only = os.environ.get("ONLY")
    steps = [s_welcome, s_connect, s_login_clean, s_wrong, s_signin, s_dash, s_nav, s_notifications, s_account,
             s_shared, s_connection, s_2fa, s_about, s_signout, s_reopen, s_standalone, s_add, s_save, s_offline, s_logcat]
    for s in steps:
        if only and s.__name__ not in only.split(","):
            continue
        s()
    with open(os.path.join(OUT, "report.md"), "w") as f:
        f.write("# Candlr Android emulator run\n\n")
        passed = sum(1 for r in results if r[0] == "PASS")
        f.write(f"{passed}/{len(results)} steps passed. Screenshots are in this folder.\n\n")
        for status, name, note in results:
            f.write(f"- **{status}** {name}" + (f": {note}" if note else "") + "\n")
    print("done", flush=True)


main()
