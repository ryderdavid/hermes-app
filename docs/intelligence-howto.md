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
  context and its prompt cache.
- Anything hard, anything with attachments, and anything the judge is unsure about stays on
  the chat's own model.

**See and correct it:** a routed reply has a line under it, "Answered by <model>", with
**Ask <main model>** beside it. One tap asks the same question again on the chat's own model.

**Choose the quick model:** Settings > Intelligence > Quick model. "Let Hermes pick" uses the
fastest model your subscriptions cover; metered models are listed last and never picked for you.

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

Open it from the branch button in a chat's header (shown when the chat has a parent or
branches). Each chat in the family is one row on a rail, with the words that started it,
whether you or Hermes made it, and whether it was merged back. Tap a row to open that chat.
In the parent, each branch also shows as a small marker at the reply it left from.

**Merge back:** from a branch, "Bring back to <parent>" posts the branch's conclusions into
the parent as one message.

## Wiki capture: keep what a round taught

Settings > Intelligence > Wiki.

- **Suggest.** After a round worth keeping (a long answer, or real tool work), a folded card
  appears: "2 notes worth keeping". **Save** writes them all to the wiki. Open the card to
  read the notes or drop one first.
- **Automatic.** Notes are saved when the round ends; the card shows what was kept.
- **Off.** Nothing is written.

Short rounds never produce a card. Notes go to the wiki folder shown under the setting, with
the same structure the wiki skills use. The wiki also works the other way: Hermes searches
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

The change applies to the next reply.

## Optional packs for richer answers

More > Extensions has four packs that are off until you turn them on. Each adds starters on
Home and follow-up actions under replies.

- **Visual replies:** What-if calculator, Walk me through, Chart it; "Show as a card" and
  "Make it adjustable" under a reply.
- **Decisions and forms:** Give me choices, Ask me first; "Offer next steps".
- **Screen mocks:** Mock a screen; "Check the hard states".
- **Canvas and status:** Map it on the canvas, Status board; "Check the numbers".

## Mind maps

More > Mind maps. A map is a Markdown nested list in your vault, so Obsidian opens the same
file.

- Tap a node to select it; tap **+** on it to add a child; type and press Enter for a sibling.
- Drag a node onto another to move it. Tap the fold dot to hide or show a subtree.
- **Outline** shows the same map as an indented list; edits in either view are the same edits.
- **Expand** on a node asks Hermes for children. They appear as ghost nodes; tap the ones to keep.
- In a chat, **Map this chat** makes a map of the conversation so far.
- Undo and redo are in the toolbar. Maps save by themselves a moment after you stop typing.

## Gemini on your Google AI Ultra plan

Settings > Gemini > Google AI Ultra. Tap **Sign in with Google**, finish in the browser, and
the page updates by itself. The sign-in is held on the gateway; the phone stores nothing.

- Models: Gemini 4 Hydrogen, Neon and Carbon, and Gemini 3.5 Flash-Lite, each with its
  thinking levels. They then appear in every model picker and as auto-route candidates.
- The plan has a monthly allowance. When it runs out the route reads "Paused until <time>";
  Hermes does not switch to another model behind your back.
- The sign-in lasts seven days; the page shows the date to sign in again by.
- This is Google's pilot and runs until 9 January 2027.

If the browser shows an error page after you sign in, copy its address and paste it into the
field on the Gemini page.
