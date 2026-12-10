# Intelligence round: auto-route, topic branches, wiki capture, mind maps, Gemini on subscription (hc-2ri)

## Why

Hermes already draws rich answers and branches chats by hand. What it lacks is judgement on
the person's behalf: which model should answer, when a chat has become two chats, what a
round taught that is worth keeping, and how rich an answer should be. Each of those today
costs taps, or does not happen. This change adds them with one rule: the app decides only
when it is sure, always says what it did, and every decision is one tap from being undone.

## What changes

- **Auto-route.** A switch at the top of the model sheet (and in Settings > Intelligence).
  On, each message is judged first: a free rule check, then a small judge model only for
  unclear messages. An easy ask runs that turn on a quick model; a chore inside a long or
  code chat is handed to a helper so the main model's context stays intact; everything else
  stays on the chat's own model. Subscription models are preferred over metered ones. A
  routed reply says "Answered by X" with **Ask <main model>** beside it. The composer's
  model pill reads "Auto · <model>".
- **Topic branches.** Three modes: Off, Suggest (default), Automatic. Suggest answers the
  message here and puts "New topic? Branch it" under it. Automatic moves a message the judge
  is very sure starts a new topic into a chat of its own, which says "Started for you" and
  offers **Undo** while it holds only that message. A branch starts from a summary of the
  parent, not a copy. Offers are slow to fire: never in the first four messages, never for a
  one-line aside, quiet for six messages after a decline, muted after two declines.
- **Branch map.** A sheet from the chat header: the chat's family as a vertical rail, newest
  at the bottom, at most three lanes, each branch one row with its title, why it left and
  whether it was brought back. Tap a row to open that chat. A branch can be merged back: its
  conclusions arrive in the parent as one message.
- **Wiki capture.** After a round worth it (a long reply, or tool work), a folded card lists
  the notes the round taught. Suggest mode: one tap saves all; a note can be dropped first.
  Automatic: saved at once, the card shows what was kept. Off by default on the gateway. The
  wiki is also context: the gateway searches it for the judge and for the agent.
- **Eagerness to enrich.** A five-step tuner (Plain, Reserved, Balanced, Eager, Showcase)
  that moves the gateway's guidance on when a card, chart or control beats prose.
- **Mind maps.** Their own feature: a two-sided tidy tree with a "+" handle on the selected
  node, an outline twin, fold, focus, undo, AI "expand this node" as ghost nodes to accept,
  and "Map this chat". A map is a Markdown nested list in the vault, so Obsidian reads it.
- **Gemini on the Google AI Ultra subscription.** The Gemini screen gains a Google AI Ultra
  group: sign in, the models (Gemini 4 Hydrogen, Neon, Carbon, Flash-Lite) with thinking
  levels, a paused state when the monthly allowance runs out, and the pilot's end date.
- **Settings > Intelligence (experimental)** holds all of the above. A gateway without the
  assist service shows one calm note and hides the controls everywhere else.

Protocol: `docs/assist-protocol.md`. A method the gateway does not know hides its feature.

M3 Expressive: `LoadingIndicator` for busy states, `FilledTonalButton` for the one main
action on a card, `TextButton` for low-emphasis actions, `SingleChoiceSegmentedButtonRow`
for three-way modes, `Slider` with stops for the tuner, list groups with segmented shapes,
`tertiary`/`tertiaryContainer` for assist's own accents, colours from the scheme only.
Deviation: the auto-route row draws a `Switch` inside a clickable `Surface` instead of a
`ListItem`, so the whole row is one 64 dp target inside the bottom sheet.
