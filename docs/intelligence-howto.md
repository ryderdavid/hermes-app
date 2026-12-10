# How to use the intelligence features

Everything here is optional, and every automatic decision says what it did and can be undone
in one tap. All of it lives under **Settings > Intelligence**. A gateway that is too old for
these features shows one note there and hides the controls everywhere else.

## Auto-route: let Hermes pick the model for each message

**Turn it on:** tap the model pill in the composer, then the **Auto-route** switch at the top
of the sheet. The pill now reads "Auto · <your model>".

**What happens:** each message is checked before it is sent. A free rule check handles the
obvious cases; a small judge model is asked only when the rules are unsure.

- An easy ask (a lookup, a rename, a conversion) runs that one turn on the quick model.
- A chore inside a long or code chat is handed to a helper, so the main model keeps its
  context and its prompt cache. The helper runs on the model set for delegation on the
  gateway, not on the quick model.
- Anything hard, anything with attachments, and anything the judge is unsure about stays on
  the chat's own model.

**See and correct it:** a routed reply has a line under it, "Answered by <model>", with
**Ask <main model>** beside it. One tap asks the same question again on the chat's own model.

**Choose the quick model:** Settings > Intelligence > Quick model. "Let Hermes pick" uses the
fastest model your subscriptions cover; metered models are listed last and never picked for you.
With no subscription model available nothing is routed, and every message goes to the chat's
own model.

## Topic branches: a chat that became two chats

Settings > Intelligence > Topic branches has three modes.

- **Off.** Nothing happens. You can still branch by hand from any reply.
- **Suggest** (default). Your message is answered where you sent it, and "New topic? Branch
  it" appears under it. Tap it to continue in a branch; tap the cross to keep the topic here.
- **Automatic.** When Hermes is very sure a message starts a new topic, it opens a new chat
  for it. That chat says "Started for you" with **Undo**, which puts the message back in the
  original chat and answers it there.

A branch starts from a short summary of the parent plus your message, not a copy of the whole
chat, so it stays fast. Offers are deliberately slow to appear: never in a chat's first four
messages, never for a one-line aside, not for six messages after you decline one, and not at
all in a chat where you declined twice.

## Branch map: see how a conversation split

Open it from the branch button in a chat's header. The button appears when the chat has a
parent or branches, and its badge counts the other chats in the family. Each chat is one row
on a rail, with the words that started it, an "auto" tag when Hermes made it, and a mark when
it was merged back. The chat you have open is filled in. Tap a row to open that chat. Deep
nesting folds into "+N nested branches"; tap it to open them out.

In the parent, each branch also shows as a small rail marker under the reply it left from.
Tap the marker to open the branch.

**Bring conclusions back:** in the map, open a branch's menu (the three dots, or a long press)
and choose **Bring conclusions back**. Hermes writes what the branch settled and sends it into
the parent as one message. The branch is then marked as merged.

## Wiki capture: keep what a round taught

Settings > Intelligence > Wiki.

- **Suggest.** After a round worth keeping (a long answer, or real tool work), a folded card
  appears: "2 notes worth keeping". **Save** writes them all to the wiki. Open the card to
  read the notes or drop one first.
- **Automatic.** Notes are saved when the round ends; the card shows what was kept.
- **Off.** Nothing is written.

Short rounds never produce a card. Notes go to the inbox folder of the wiki shown under the
setting. A note that holds a password or key is refused, and the card says so. Capture, wiki
search and wiki-stored mind maps all need the wiki's folder set on the gateway
(`assist.capture.wiki_path`). The wiki also works the other way: Hermes searches
it for context when a question touches something already written down.

## Eagerness to enrich: how readily answers become cards

Settings > Intelligence > Answers. Five steps:

| Step | What you get |
|---|---|
| Plain | Prose only. A card or chart only when you ask. |
| Reserved | Prose first. Something visual only when it clearly beats a paragraph. |
| Balanced | A table, chart or card when the answer has that shape. The default. |
| Eager | Reaches for visuals and controls whenever they could help. |
| Showcase | The richest form that fits, with follow-up controls offered freely. |

The change applies to chats started after it; a chat already open keeps the level it began with.

## Optional packs for richer answers

More > Extensions has four packs that are off until you turn them on. Each adds starters on
Home and follow-up actions under replies.

- **Visual replies:** What-if calculator, Walk me through, Chart it; "Show as a card" and
  "Make it adjustable" under a reply.
- **Decisions and forms:** Give me choices, Ask me first; "Offer next steps".
- **Screen mocks:** Mock a screen; "Check the hard states".
- **Canvas and status:** Map it on the canvas, Status board; "Check the numbers".

## Mind maps

More > Mind maps. A map is a Markdown nested list. When the gateway has a wiki, maps are notes
in its "Mind Maps" folder, so Obsidian opens the same file; otherwise they stay on the phone
and move to the wiki the first time one is there.

- **Select and edit:** tap a node to select it; tap it again, or double-tap, to edit its text.
- **Add:** the large **+** beside a selected node adds a child, the small **+** below it adds
  a sibling. While typing, Enter starts the next sibling, and the bar above the keyboard has
  Sibling, Child, Outdent, Indent and Done.
- **Move:** long-press a node and drag it onto another. The target is ringed.
- **Fold:** tap the dot on a node to hide its branch; the dot then shows how many are hidden.
- **Focus:** select a node and choose Focus to see that branch as its own map.
- **Outline:** the list button shows the same map as an indented list. Both views share one
  undo history.
- **Expand:** select a node and choose **Expand**. Hermes proposes children as dashed ghost
  nodes. Tap one to keep it, or use **Add all** or **Dismiss** in the bar. Nothing is added
  until you accept it.
- **Map this chat:** in a chat, open the chat menu (the mark at the top right) and choose
  **Map this chat**. Hermes draws the conversation as a map and opens it.
- **Save and share:** maps save by themselves a moment after a change. The menu exports OPML
  or an Obsidian Canvas, and shares the Markdown.
- A wide screen draws the map on both sides of the centre; a phone draws it to the right.

## Gemini on your Google AI Ultra plan

This route is off until it is switched on at the gateway (`google_ai_ultra.enabled`). Until
then the page says so and offers no sign-in.

Settings > Gemini > Google AI Ultra. Tap **Sign in with Google**, finish in the browser, and
the page updates by itself. The sign-in is held on the gateway; the phone stores nothing.

- Models: Gemini 4 Hydrogen, Neon and Carbon, and Gemini 3.5 Flash-Lite, each with its
  thinking levels. They then appear in every model picker and as auto-route candidates.
- The plan has a monthly allowance. When it runs out the route reads "Paused until <time>";
  Hermes does not switch to another model behind your back.
- The page shows the date to sign in again by.
- This is Google's pilot and runs until 9 January 2027.

If the browser shows an error page after you sign in, copy its address and paste it into the
field on the Gemini page.
