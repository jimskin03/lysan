# Voice Commands & Kõnele Rewrite Rules

Lysan includes Kõnele-inspired **spoken editing commands** and a **TSV rewrite rule engine** (`UtteranceRewriter`) applied after TinyASR's punctuation pass and before committing text into the app.

## Built-in Spoken Editing Commands

Trailing auto-punctuation added by TinyASR (`.`, `?`, `!`, `,`, `;`, `:`, and CJK equivalents) is automatically stripped when matching commands, so `"New line."` and `"Delete that!"` work reliably.

| Spoken Phrase | Resulting Action |
| :--- | :--- |
| `"new line"`, `"next line"` | Insert `\n` (no leading space) |
| `"new paragraph"`, `"next paragraph"` | Insert `\n\n` (no leading space) |
| `"delete that"`, `"scratch that"`, `"undo that"`, `"undo"` | Delete the last committed voice utterance |
| `"delete word"`, `"delete last word"` | Delete the previous word |
| `"backspace"` | Trigger single Backspace |
| `"clear all"`, `"delete everything"` | Select all and clear the text field |
| `"select all"` | `android.R.id.selectAll` |
| `"copy"`, `"copy that"` | `android.R.id.copy` |
| `"cut"`, `"cut that"` | `android.R.id.cut` |
| `"paste"`, `"paste that"` | `android.R.id.paste` |
| `"press enter"`, `"send that"`, `"submit"` | Run the field's editor action (or Enter) |
| `"period"`, `"full stop"` | Insert `.` (no leading space) |
| `"comma"` | Insert `,` (no leading space) |
| `"question mark"` | Insert `?` (no leading space) |
| `"exclamation mark"`, `"exclamation point"` | Insert `!` (no leading space) |
| `"literal <phrase>"` | Escape hatch — commits `<phrase>` verbatim |

Toggle all built-in commands in **Settings → Voice typing → Voice editing commands**.

## Kõnele-Compatible TSV Rewrite Rules

Open **Settings → Voice typing → Voice rewrite rules** to edit, reset, or import `.tsv` files. You can also tap any `.tsv` file in your Android Files app to import it via `ACTION_VIEW`.

### Syntax

- One rule per line, separated by a **Tab** (`\t`): `Utterance<TAB>Replacement`
- Lines starting with `#` are comments. Header rows (`Utterance\tReplacement`) are skipped automatically.
- **Literal rules** match case-insensitively on word boundaries (`\b...\b`).
- **Regex rules** start with `re:` and compile as case-insensitive regular expressions supporting `$1`, `$2`, ... capture groups.
- Escape sequences `\n`, `\t`, and `\\` are supported in `Replacement`.

### Execution Order

1. Active TSV rewrite rules run sequentially on the finalized text.
2. If *Voice editing commands* is enabled, the rewritten text is checked against `"literal <phrase>"` and the built-in command table.
3. Smart spacing automatically prepends a space when the text before the cursor ends with a non-whitespace character and the new text doesn't start with punctuation or a newline.

### Example TSV Table

```tsv
# Utterance	Replacement
smiley face	:)
thumbs up	👍
shrug emoji	¯\_(ツ)_/¯
my email	alex@example.com
re:hashtag\s+(\w+)	#$1
re:arrow\s+(\w+)	→ $1
re:todo\s+(.+)	[ ] $1
```
