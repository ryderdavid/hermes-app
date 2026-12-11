"""Builds two MockStudio `mock` payloads and a board page that renders them
with the app's own android-m3e pack (hermes-compose assets)."""
import html, json, pathlib, sys

PACK_CSS = pathlib.Path(__file__).resolve().parents[3].joinpath("app/src/main/assets/hermes/mock_studio/packs/m3e.css").read_text()
OUT = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path(__file__).parent
OUT.mkdir(parents=True, exist_ok=True)

PIN_FILLED = "M640-760v280l68 68q6 6 9 13.5t3 15.5v23q0 17-11.5 28.5T680-320H520v234q0 17-11.5 28.5T480-46q-17 0-28.5-11.5T440-86v-234H280q-17 0-28.5-11.5T240-360v-23q0-8 3-15.5t9-13.5l68-68v-280q-17 0-28.5-11.5T280-800q0-17 11.5-28.5T320-840h320q17 0 28.5 11.5T680-800q0 17-11.5 28.5T640-760Z"
PIN_OUTLINE = PIN_FILLED + "M354-400h252l-46-46v-314H400v314l-46 46Zm126 0Z"


def E(tag, cls=None, attrs=None, *children):
    a = dict(attrs or {})
    if cls:
        a["class"] = cls
    n = {"tag": tag}
    if a:
        n["attrs"] = a
    kids = [c for c in children if c is not None]
    if kids:
        n["children"] = kids
    return n


def icon(name, cls="pk-icon"):
    return E("i", cls, {"data-icon": name, "aria-hidden": "true"})


def svg_icon(d, cls="pin"):
    return E("svg", cls, {"viewBox": "0 -960 960 960", "width": "24", "height": "24", "aria-hidden": "true"},
             E("path", None, {"d": d, "fill": "currentColor", "fill-rule": "evenodd"}))


def icon_button(name, label):
    return E("button", "pk-icon-button", {"aria-label": label}, icon(name))


def R(selector, **decl):
    return {"selector": selector, "declarations": [[k.replace("_", "-"), v] for k, v in decl.items()]}


def count(nodes):
    def c(n):
        return 0 if isinstance(n, str) else 1 + sum(c(k) for k in n.get("children", []))
    return sum(c(n) for n in nodes)


# ------------------------------------------------------------- Mock 1: model picker

def pin_button(pinned, model):
    return E("button", "pinbtn" + (" on" if pinned else ""),
             {"aria-label": ("Unpin " if pinned else "Pin ") + model, "aria-pressed": "true" if pinned else "false"},
             svg_icon(PIN_FILLED if pinned else PIN_OUTLINE))


def model_row(label, mid, *, sub=None, pinned=False, selected=False, disabled=False, mid_attr=None):
    a = {"role": "option", "aria-selected": "true" if selected else "false"}
    if mid_attr:
        a["data-mid"] = mid_attr
    cls = "pk-row mrow" + (" sel" if selected else "") + (" off" if disabled else "")
    text = E("div", "mtext", None, E("span", "mlabel", None, label), E("small", "mid", None, sub or mid))
    trail = [pin_button(pinned, label)]
    if selected:
        trail.append(E("i", "pk-icon check", {"data-icon": "check", "aria-label": "Selected"}))
    return E("li", cls, a, text, E("div", "trail", None, *trail))


def group(title, rows, *, note=None, pinned_head=False, mid=None):
    head_kids = []
    if pinned_head:
        head_kids.append(svg_icon(PIN_FILLED, "pin headpin"))
    head_kids.append(E("span", None, None, title))
    head = E("div", "ghead" + (" pinned" if pinned_head else ""), {"data-mid": mid} if mid else None, *head_kids)
    parts = [head]
    if note:
        parts.append(E("small", "gnote", None, note))
    parts.append(E("ul", "pk-list", {"role": "listbox", "aria-label": title}, *rows))
    return E("section", "group" + (" pinnedgroup" if pinned_head else ""), None, *parts)


def model_sheet():
    pinned = group("Pinned", [
        model_row("Claude Opus 5.5", "claude-opus-5-5", sub="Claude subscription", pinned=True, selected=True, mid_attr="pinned-row"),
        model_row("GPT-5.5", "gpt-5.5", sub="OpenAI Codex", pinned=True),
        model_row("Kimi K3", "kimi", sub="OpenRouter", pinned=True),
    ], pinned_head=True, mid="pinned-section")
    pinned_empty = E("div", "pinhint", None,
                     svg_icon(PIN_OUTLINE, "pin"),
                     E("p", None, None, "Pin the models you switch to often. They stay at the top of this list in every chat."))
    providers = [
        group("Claude subscription", [
            model_row("Claude Opus 5.5", "claude-opus-5-5", pinned=True, selected=True),
            model_row("Claude Sonnet 5.5", "claude-sonnet-5-5"),
            model_row("Claude Haiku 5", "claude-haiku-5"),
        ]),
        group("OpenAI Codex", [
            model_row("GPT-5.5", "gpt-5.5", pinned=True, mid_attr="provider-pinned"),
            model_row("GPT-5.5 mini", "gpt-5.5-mini"),
        ]),
        group("Google", [
            model_row("Gemini 4 Neon", "gemini-4-neon"),
            model_row("Gemini 4 Carbon", "gemini-4-carbon"),
        ]),
        group("OpenRouter", [
            model_row("Kimi K3", "kimi", pinned=True),
            model_row("GLM 5", "glm"),
        ]),
        group("Nous Portal", [
            model_row("Hermes 5 405B", "hermes-5-405b", disabled=True),
        ], note="Sign in to Nous Portal on the computer to use these."),
    ]
    populated = E("div", None, {"data-state": "populated"}, pinned, *providers)
    empty = E("div", None, {"data-state": "empty"}, pinned_empty,
              group("Claude subscription", [
                  model_row("Claude Opus 5.5", "claude-opus-5-5", selected=True),
                  model_row("Claude Sonnet 5.5", "claude-sonnet-5-5"),
              ]),
              group("OpenAI Codex", [model_row("GPT-5.5", "gpt-5.5")]))
    error = E("div", "errstate", {"data-state": "error"},
              E("i", "pk-icon pk-status-error big", {"data-icon": "cloud_off", "aria-hidden": "true"}),
              E("h3", None, None, "Couldn't load models"),
              E("p", None, None, "The gateway didn't answer. Your pins are saved on this phone and come back when it does."),
              E("button", "pk-button", None, icon("refresh"), "Retry"))

    peek = E("header", "pk-chrome peek", {"aria-hidden": "true"},
             icon_button("arrow_back", "Back"), E("h1", None, None, "Release notes draft"), icon_button("more_vert", "More"))
    sheet = E("section", "sheet", {"role": "dialog", "aria-label": "Model for this chat"},
              E("div", "handle", {"aria-hidden": "true"}),
              E("h2", "stitle", None, "Model for this chat"),
              E("label", "search", None, icon("search"), E("input", None, {"type": "text", "placeholder": "Search models", "aria-label": "Search models"})),
              E("div", "mlist", None, populated, empty, error))
    tree = [peek, E("div", "scrim", {"aria-hidden": "true"}), sheet]

    rules = [
        R(".scrim", position="absolute", inset="0", background_color="rgb(0 0 0 / 0.32)", z_index="1"),
        R(".sheet", position="relative", z_index="2", margin_top="8px", flex="1 0 auto", display="flex", flex_direction="column",
          background_color="var(--pk-surface-container-low)", border_radius="28px 28px 0 0", padding_bottom="24px"),
        R(".handle", width="32px", height="4px", border_radius="2px", background_color="var(--pk-outline-variant)", margin="16px auto 12px"),
        R(".stitle", padding="0 24px", font="var(--pk-type-title-large)", font_weight="500"),
        R(".search", display="flex", align_items="center", gap="12px", margin="12px 16px", min_height="56px", padding="0 16px",
          border="1px solid var(--pk-outline)", border_radius="28px", color="var(--pk-on-surface-variant)"),
        R(".search input", flex="1", min_width="0", border="0", background="transparent", outline="none", font="var(--pk-type-body)"),
        R(".group", padding="0 16px 12px"),
        R(".ghead", display="flex", align_items="center", gap="6px", padding="8px 4px", font="var(--pk-type-label)", color="var(--pk-primary)"),
        R(".ghead.pinned", color="var(--pk-on-surface)"),
        R(".headpin", width="18px", height="18px", color="var(--pk-primary)"),
        R(".gnote", display="block", padding="0 4px 8px", font="var(--pk-type-body-small)", color="var(--pk-on-surface-variant)"),
        R(".mrow", display="flex", align_items="center", background_color="var(--pk-surface-container)"),
        R(".pinnedgroup .mrow", background_color="var(--pk-surface-container-high)"),
        R(".mrow.sel", background_color="var(--pk-secondary-container)", color="var(--pk-on-secondary-container)"),
        R(".mrow.off", opacity="0.38"),
        R(".mtext", flex="1", min_width="0", display="flex", flex_direction="column"),
        R(".mlabel", font="var(--pk-type-body-large)"),
        R(".mid", font="var(--pk-type-body-small)", color="var(--pk-on-surface-variant)", white_space="nowrap", overflow="hidden", text_overflow="ellipsis"),
        R(".trail", display="flex", align_items="center", gap="0", margin_right="-8px"),
        R(".check", color="var(--pk-primary)", margin="0 8px 0 4px"),
        R(".pinbtn", display="inline-flex", align_items="center", justify_content="center", width="48px", height="48px", border="0",
          border_radius="var(--pk-radius-full)", background="transparent", color="var(--pk-on-surface-variant)"),
        R(".pinbtn.on", color="var(--pk-primary)"),
        R(".pinbtn svg, .pinhint svg", width="22px", height="22px", flex="none"),
        R(".pinhint", display="flex", gap="12px", align_items="flex-start", margin="4px 16px 12px", padding="12px 16px",
          border="1px dashed var(--pk-outline-variant)", border_radius="16px", color="var(--pk-on-surface-variant)", font="var(--pk-type-body-small)"),
        R(".errstate", display="flex", flex_direction="column", align_items="center", gap="12px", padding="48px 32px", text_align="center"),
        R(".errstate p", color="var(--pk-on-surface-variant)", font="var(--pk-type-body-small)"),
        R(".big", width="48px", height="48px"),
    ]
    return {"pack": "android-m3e", "targets": ["android-m3e"], "tree": tree, "rules": rules}


# ------------------------------------------------------------- Mock 2: project page

def chat_row(title, sub, when, *, busy=False):
    mark = E("span", "cmark" + (" busy" if busy else ""), {"aria-hidden": "true"}, title[:1])
    return E("li", "pk-row crow", None,
             mark,
             E("div", "ctext", None, E("span", "ctitle", None, title), E("small", "csub", None, sub)),
             E("time", "cwhen", None, when))


def issue(id_, title, *, prio="P2", kind="task", epic=None, status=None, worker=None):
    meta = [E("span", "iid", None, id_), E("span", "chipmini", None, prio), E("span", "chipmini", None, kind)]
    if epic:
        meta.append(E("span", "chipmini epic", None, epic))
    kids = [E("div", "imeta", None, *meta), E("p", "ititle", None, title)]
    if worker:
        kids.append(E("div", "iworker", None, E("span", "dot", {"aria-hidden": "true"}), E("small", None, None, worker)))
    if status:
        kids.append(E("small", "istatus " + status[0], None, status[1]))
    return E("article", "pk-card issue", None, *kids)


def section_head(title, sub, *actions, mid=None):
    return E("div", "shead", {"data-mid": mid} if mid else None,
             E("div", "stext", None, E("h2", None, None, title), E("small", None, None, sub) if sub else None),
             *actions)


def lane(name, n, cards):
    return E("section", "lane", {"aria-label": name},
             E("div", "lhead", None, E("h3", None, None, name), E("span", "badge", None, str(n))),
             *cards)


def project_page():
    chats_pop = E("div", None, {"data-state": "populated"},
                  E("ul", "pk-list", {"aria-label": "Chats"},
                    chat_row("Pinned models in the picker", "Working · claude-opus-5-5", "now", busy=True),
                    chat_row("Board always-on layout", "You: chats above the board", "12m"),
                    chat_row("versionCode 6 release", "Signed APK verified", "2h"),
                    chat_row("Composer fold regression", "Fixed in 3.0.0-compose.5", "Yesterday")),
                  E("button", "morechats", {"data-mid": "show-all-chats"}, E("span", None, None, "Show all 11 chats"), icon("expand_more")))
    chats_empty = E("div", "inlinempty", {"data-state": "empty"},
                    icon("forum"), E("p", None, None, "No chats in this project yet. Start one and it lands here, above the board."))
    chats_err = E("div", None, {"data-state": "error"},
                  E("ul", "pk-list", None,
                    chat_row("Pinned models in the picker", "Working · claude-opus-5-5", "now", busy=True),
                    chat_row("Board always-on layout", "You: chats above the board", "12m")))

    chats = E("section", "pane chats", {"aria-label": "Chats"},
              section_head("Chats", "11 in this project", mid="chats-head"),
              chats_pop, chats_empty, chats_err)

    run = E("button", "runstrip", {"data-mid": "run-strip", "aria-pressed": "false"},
            E("i", "pk-icon pk-status-info", {"data-icon": "play_arrow", "aria-hidden": "true"}),
            E("div", "rtext", None, E("span", None, None, "Epic run · Project page refresh"), E("small", None, None, "2 of 5 issues done · 1 worker running")),
            E("progress", None, {"value": "40", "max": "100", "aria-label": "Run progress"}))

    def chip(label, n, sel=False):
        return E("button", "pk-chip", {"role": "tab", "aria-selected": "true" if sel else "false"}, label, E("span", "cnt", None, n))

    filters = E("div", "filters", {"role": "tablist", "aria-label": "Board columns", "data-mid": "column-chips"},
                chip("In progress", "2", True), chip("Ready", "6"), chip("Blocked", "1"), chip("Other open", "2"), chip("Done", "18"))

    phone_cards = E("div", "phonecards", None,
                    issue("hmc-41", "Pinned section in the model picker", prio="P1", kind="feature", epic="hmc-40",
                          worker="Worker · claude-opus-5-5 · 6 min"),
                    issue("hmc-43", "Project page: chats above an always-on board", prio="P1", kind="feature", epic="hmc-40"))

    lanes = E("div", "lanes", None,
              lane("In progress", 2, [
                  issue("hmc-41", "Pinned section in the model picker", prio="P1", kind="feature", epic="hmc-40", worker="Worker · 6 min"),
                  issue("hmc-43", "Chats above an always-on board", prio="P1", kind="feature", epic="hmc-40")]),
              lane("Ready", 6, [
                  issue("hmc-44", "Persist pins per device", kind="task"),
                  issue("hmc-45", "Board section empty and no-Beads states", kind="task")]),
              lane("Blocked", 1, [
                  issue("hmc-39", "Drag to reorder pins", prio="P3", kind="feature", status=("warn", "Waiting on hmc-41"))]))

    board_pop = E("div", None, {"data-state": "populated"}, run, filters, phone_cards, lanes)
    board_empty = E("div", None, {"data-state": "empty"},
                    E("div", "inlinempty", None, icon("checklist"),
                      E("p", None, None, "No Beads in this project's folder yet."),
                      E("button", "pk-button tonal", None, "Ask Hermes to set up Beads")))
    board_err = E("div", None, {"data-state": "error"},
                  E("div", "inlinempty err", None, E("i", "pk-icon pk-status-error", {"data-icon": "error", "aria-hidden": "true"}),
                    E("p", None, None, "Couldn't read the board. Chats above still work."),
                    E("button", "pk-button tonal", None, icon("refresh"), "Retry")))

    board = E("section", "pane board", {"aria-label": "Board"},
              section_head("Board", "14 open · updated 2 min ago", icon_button("refresh", "Refresh board"), mid="board-head"),
              board_pop, board_empty, board_err)

    chrome = E("header", "pk-chrome", None,
               icon_button("arrow_back", "Back"),
               E("div", "ttl", None, E("h1", None, None, "hermes-compose"), E("small", None, None, "Project")),
               icon_button("folder", "Project files"))
    main = E("main", "pk-list-detail page", None, chats, board)
    fab = E("button", "pk-fab xfab", {"aria-label": "New chat", "data-mid": "new-chat"}, icon("add"), E("span", None, None, "New chat"))
    tree = [chrome, main, fab]

    X = '.pk-root[data-width-class="expanded"]'
    rules = [
        R(".pk-chrome .ttl", flex="1", display="flex", flex_direction="column", min_width="0"),
        R(".pk-chrome .ttl h1", font="var(--pk-type-title-large)"),
        R(".pk-chrome .ttl small", color="var(--pk-on-surface-variant)", font="var(--pk-type-caption)"),
        R(".page", padding="0 16px 88px"),
        R(".shead", display="flex", align_items="center", gap="8px", padding="16px 4px 8px"),
        R(".stext", flex="1", display="flex", flex_direction="column"),
        R(".stext h2", font="var(--pk-type-title)", font_size="18px"),
        R(".stext small", color="var(--pk-on-surface-variant)", font="var(--pk-type-caption)"),
        R(".crow", display="flex", align_items="center"),
        R(".cmark", display="inline-flex", align_items="center", justify_content="center", flex="none", width="40px", height="40px",
          border_radius="14px", background_color="var(--pk-secondary-container)", color="var(--pk-on-secondary-container)", font="var(--pk-type-title)"),
        R(".cmark.busy", background_color="var(--pk-primary-container)", color="var(--pk-on-primary-container)", border_radius="50% 40% 50% 40%",
          outline="2px solid var(--pk-primary)", outline_offset="2px"),
        R(".ctext", flex="1", min_width="0", display="flex", flex_direction="column"),
        R(".ctitle", white_space="nowrap", overflow="hidden", text_overflow="ellipsis"),
        R(".csub", color="var(--pk-on-surface-variant)", font="var(--pk-type-body-small)", white_space="nowrap", overflow="hidden", text_overflow="ellipsis"),
        R(".cwhen", color="var(--pk-on-surface-variant)", font="var(--pk-type-caption)"),
        R(".morechats", display="flex", align_items="center", justify_content="center", gap="4px", width="100%", min_height="48px", margin_top="4px",
          border="0", background="transparent", color="var(--pk-primary)", font="var(--pk-type-label)"),
        R(".inlinempty", display="flex", flex_direction="column", align_items="center", gap="8px", padding="24px 16px", text_align="center",
          border_radius="16px", background_color="var(--pk-surface-container-low)", color="var(--pk-on-surface-variant)", font="var(--pk-type-body-small)"),
        R(".inlinempty.err", background_color="var(--pk-error-container)"),
        R(".pk-button.tonal", background_color="var(--pk-secondary-container)", color="var(--pk-on-secondary-container)"),
        R(".board", border_top="1px solid var(--pk-outline-variant)", margin_top="12px"),
        R(".runstrip", display="flex", flex_wrap="wrap", align_items="center", gap="8px 12px", width="100%", padding="12px 16px", margin_bottom="8px",
          border="0", border_radius="16px", background_color="var(--pk-surface-container-high)", color="inherit", text_align="left"),
        R(".rtext", flex="1", display="flex", flex_direction="column", font="var(--pk-type-label)"),
        R(".rtext small", color="var(--pk-on-surface-variant)", font="var(--pk-type-caption)"),
        R(".runstrip progress", flex="1 0 100%", height="4px", accent_color="var(--pk-primary)"),
        R(".filters", display="flex", gap="8px", overflow_x="auto", padding="4px 0 12px", scrollbar_width="none"),
        R(".cnt", font="var(--pk-type-caption)", opacity="0.8"),
        R(".phonecards", display="flex", flex_direction="column", gap="8px"),
        R(".issue", display="flex", flex_direction="column", gap="6px", background_color="var(--pk-surface-container)", border_radius="16px"),
        R(".imeta", display="flex", flex_wrap="wrap", gap="6px", align_items="center"),
        R(".iid", font="var(--pk-type-caption)", color="var(--pk-on-surface-variant)", font_family="ui-monospace, monospace"),
        R(".chipmini", font="var(--pk-type-caption)", padding="0 8px", border_radius="8px", background_color="var(--pk-surface-container-highest)", color="var(--pk-on-surface-variant)"),
        R(".chipmini.epic", background_color="var(--pk-primary-container)", color="var(--pk-on-primary-container)"),
        R(".ititle", font="var(--pk-type-body)"),
        R(".iworker", display="flex", align_items="center", gap="6px", color="var(--pk-on-surface-variant)", font="var(--pk-type-caption)"),
        R(".dot", width="8px", height="8px", border_radius="50%", background_color="var(--pk-status-info)"),
        R(".istatus.warn", color="var(--pk-status-warning)", font="var(--pk-type-caption)"),
        R(".lanes", display="none"),
        R(".badge", font="var(--pk-type-caption)", padding="0 8px", border_radius="10px", background_color="var(--pk-surface-container-highest)"),
        R(".xfab", width="auto", gap="12px", padding="0 20px", font="var(--pk-type-label)"),
        # Expanded: chats left as a list pane, board lanes on the right.
        R(X, padding_left="0"),
        R(f"{X} > .xfab", position="absolute", top="auto", left="auto", right="24px", bottom="24px"),
        R(f"{X} .page", padding_bottom="96px"),
        R(f"{X} .pk-list-detail > :first-child", flex="0 0 320px"),
        R(f"{X} .board", border_top="0", margin_top="0"),
        R(f"{X} .filters, {X} .phonecards", display="none"),
        R(f"{X} .lanes", display="flex", gap="12px", align_items="flex-start"),
        R(".lane", flex="1 1 0", min_width="0", display="flex", flex_direction="column", gap="8px", padding="12px", border_radius="28px",
          background_color="var(--pk-surface-container-low)"),
        R(".lhead", display="flex", align_items="center", gap="8px", padding="4px 8px"),
        R(".lhead h3", flex="1", white_space="nowrap", overflow="hidden", text_overflow="ellipsis"),
    ]
    return {"pack": "android-m3e", "targets": ["android-m3e"], "tree": tree, "rules": rules}


# ------------------------------------------------------------- render

VOID = {"br", "hr", "img", "input", "wbr", "col"}


def to_html(n):
    if isinstance(n, str):
        return html.escape(n)
    attrs = "".join(f' {k}="{html.escape(v, quote=True)}"' for k, v in n.get("attrs", {}).items())
    inner = "".join(to_html(c) for c in n.get("children", []))
    t = n["tag"]
    return f"<{t}{attrs}>" if t in VOID else f"<{t}{attrs}>{inner}</{t}>"


def scoped_css(rules, scope):
    out = []
    for r in rules:
        sels = []
        for s in r["selector"].split(","):
            s = s.strip()
            sels.append(s.replace(".pk-root", scope + ".pk-root", 1) if s.startswith(".pk-root") else f"{scope} {s}")
        body = ";".join(f"{k}:{v}" for k, v in r["declarations"])
        out.append(f"{', '.join(sels)}{{{body}}}")
    return "\n".join(out)


mocks = [
    ("model-picker", "Model picker · Pinned section", model_sheet(), [
        "<b>Pinned</b> sits first, above the provider groups, with its own pin header.",
        "Each row gets a 48dp pin toggle; filled = pinned. Pinned models still show in their provider group, so you can unpin from either place.",
        "Pinned rows show the provider underneath, since they're out of their group.",
        "Search filters Pinned too. Pins are kept per device, ordered by when you pinned them (drag to reorder can come later).",
        "<b>Empty</b> state: a quiet dashed hint instead of an empty header. <b>Error</b>: pins are local, so they survive a failed model load.",
    ]),
    ("project-page", "Project page · Chats above an always-on board", project_page(), [
        "The board is no longer a separate screen behind a row or app-bar icon. It's always on the project page, under Chats.",
        "<b>Phone</b>: the latest 4 chats, then <i>Show all 11 chats</i>. The board follows, with its run strip and a column chip row (counts included) in place of the swipe tabs, so swiping doesn't fight the page scroll.",
        "<b>Unfolded / expanded</b>: list-detail, with chats on the left and board lanes on the right. Switch Width to Expanded to see it.",
        "Each half fails on its own: no chats shows a hint and the board still loads; a board error keeps chats usable.",
        "The app-bar Board icon goes away (the board's already on the page). Tapping an issue still opens its detail. The FAB stays <i>New chat</i>.",
    ]),
]

for slug, _, payload, _ in mocks:
    n = count(payload["tree"])
    assert n <= 400, (slug, n)
    (OUT / f"{slug}.mock.json").write_text(json.dumps(payload, indent=1))
    print(slug, "elements:", n, "rules:", len(payload["rules"]))

frames = []
css = [PACK_CSS]
for i, (slug, title, payload, notes) in enumerate(mocks):
    scope = f"#m{i}"
    css.append(scoped_css(payload["rules"], scope))
    body = "".join(to_html(n) for n in payload["tree"])
    note_html = "".join(f"<li>{t}</li>" for t in notes)
    frames.append(f"""
<section class="card" data-slug="{slug}">
  <h2>{title}</h2>
  <div class="ctl" data-for="m{i}">
    <div class="seg" data-k="state"><button aria-pressed="true" value="populated">Populated</button><button aria-pressed="false" value="loading">Loading</button><button aria-pressed="false" value="empty">Empty</button><button aria-pressed="false" value="error">Error</button></div>
    <div class="seg" data-k="width"><button aria-pressed="true" value="compact">Compact</button><button aria-pressed="false" value="expanded">Expanded</button></div>
  </div>
  <div class="viewport"><div class="device" data-w="compact"><div id="m{i}" class="pk-root" data-pack="android-m3e" data-state="populated" data-width-class="compact" data-theme="light">{body}</div></div></div>
  <ul class="notes">{note_html}</ul>
</section>""")

BOARD_CSS = """
:root{color-scheme:light dark;--bg:#f3edf7;--fg:#1d1b20;--muted:#49454f;--card:#fef7ff;--line:#cac4d0;--acc2:#e8def8}
@media (prefers-color-scheme:dark){:root{--bg:#0f0d13;--fg:#e6e0e9;--muted:#cac4d0;--card:#1d1b20;--line:#49454f;--acc2:#4a4458}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:15px/1.45 Roboto,system-ui,sans-serif}
.top{padding:20px 16px 4px;max-width:1200px;margin:0 auto}.top h1{margin:0;font:500 22px/28px Roboto,system-ui,sans-serif}.top p{margin:4px 0 0;color:var(--muted);font-size:13px}
.mboard{display:flex;flex-wrap:wrap;gap:16px;padding:16px;max-width:1200px;margin:0 auto;align-items:flex-start}
.card{flex:1 1 440px;min-width:0;background:var(--card);border-radius:28px;padding:16px;border:1px solid var(--line)}
.card h2{margin:0 0 10px;font:500 17px/24px Roboto,system-ui,sans-serif}
.ctl{display:flex;flex-wrap:wrap;gap:8px;margin-bottom:12px}
.seg{display:inline-flex;border:1px solid var(--line);border-radius:20px;overflow:hidden}
.seg button{min-height:40px;padding:0 12px;border:0;background:transparent;color:var(--fg);font:500 13px Roboto,system-ui,sans-serif}
.seg button+button{border-left:1px solid var(--line)}.seg button[aria-pressed=true]{background:var(--acc2)}
.viewport{overflow:hidden;border-radius:24px;border:1px solid var(--line)}
.device{transform-origin:top left}
.device .pk-root{min-height:820px;overflow:hidden}
.notes{margin:14px 0 0;padding-left:18px;color:var(--muted);font-size:13.5px}.notes li{margin:4px 0}.notes b{color:var(--fg)}
"""

BOARD_JS = """
(function(){
  var mq=window.matchMedia('(prefers-color-scheme: dark)');
  function theme(){var t=mq.matches?'dark':'light';
    document.querySelectorAll('.pk-root').forEach(function(r){r.setAttribute('data-theme',t)});}
  if(mq.addEventListener)mq.addEventListener('change',theme);theme();
  var W={compact:412,expanded:1024};
  function fit(){document.querySelectorAll('.device').forEach(function(d){
    var w=W[d.getAttribute('data-w')],vp=d.parentNode,s=Math.min(1,vp.clientWidth/w);
    d.style.width=w+'px';d.style.transform='scale('+s+')';d.style.marginLeft=s<1?'0':Math.max(0,(vp.clientWidth-w)/2)+'px';
    vp.style.height=Math.ceil(d.firstElementChild.offsetHeight*s)+'px';});}
  document.querySelectorAll('.pk-root [data-state="populated"]').forEach(function(p){
    [p].concat([].slice.call(p.querySelectorAll('*'))).forEach(function(e){for(var i=0;i<e.childNodes.length;i++){var c=e.childNodes[i];
      if(c.nodeType===3&&c.textContent.trim()){e.setAttribute('data-pk-skeleton','');break;}}});});
  document.querySelectorAll('.ctl').forEach(function(ctl){
    var root=document.getElementById(ctl.getAttribute('data-for'));
    ctl.querySelectorAll('.seg').forEach(function(seg){
      seg.addEventListener('click',function(ev){var b=ev.target.closest('button');if(!b)return;
        seg.querySelectorAll('button').forEach(function(x){x.setAttribute('aria-pressed',x===b?'true':'false')});
        if(seg.getAttribute('data-k')==='state'){
          if(b.value==='loading'){root.setAttribute('data-state','populated');root.setAttribute('data-derived-loading','');}
          else{root.removeAttribute('data-derived-loading');root.setAttribute('data-state',b.value);}
        }else{root.setAttribute('data-width-class',b.value);root.parentNode.setAttribute('data-w',b.value);}
        fit();});});});
  window.addEventListener('resize',fit);fit();setTimeout(fit,250);
})();
"""

page = f"""<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Mock Studio board · Pinned models + always-on project board</title>
<style>{chr(10).join(css)}
{BOARD_CSS}</style></head><body>
<header class="top"><h1>Mock Studio board</h1><p>hermes-compose · Android M3E pack · v1. Switch state and width on each mock. The theme follows your appearance setting.</p></header>
<main class="mboard">{''.join(frames)}</main>
<script>{BOARD_JS}</script></body></html>"""
(OUT / "board-v1.html").write_text(page)
print("board bytes:", len(page.encode()))
