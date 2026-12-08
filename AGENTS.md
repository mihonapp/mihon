# Kybio

## Code

- Android app in Kotlin and Jetpack Compose, split into Gradle modules (`app`, `domain`, `data`,
  `presentation-core`, `source-api`, ...).
- Comment only a non-obvious why: a constraint, a workaround or a decision the code can't show, as short as it can
  be. Short KDoc is fine on any declaration whose purpose its name doesn't make clear. No comments that restate the
  code, no section banners, no TODOs without an issue.
- No speculative abstractions, settings or "just in case" error handling.
- Write for the reader, not the line limit. Break complex expressions over lines and name their intermediate
  values rather than packing logic onto one line.
- Prefer plain values and direct calls. Add indirection only when something actually needs it.
- Don't shadow names. When two values would clash, give each a name that says what it is, not an arbitrary
  variant of the other.
- Add behaviour through the shared interface so every implementation gets it, rather than casting to one concrete
  type to special-case it.
- Every file holding substantial code copied from elsewhere names its source, copyright holders and licence in
  its header, wherever the code lands: `// From <repo url>` for a verbatim copy or `// Adapted from <repo url>` for
  code that was modified, split or taken partially, followed by `// Copyright <holders>, <licence>`. A source file
  that already has such a header keeps it. Licence texts reach users through the app's licences screen, not the
  repo. Code taken from a pull request to this repo needs no header; the commit credits it instead.

## Scope

- Stay on the task and match the surrounding code. Report unrelated issues instead of fixing them.
- Don't touch `gradle/` unless asked.

## Verification

Run `./gradlew check` before committing and fix what fails; never skip or disable a check. If you can't run it,
stop and tell the user.

A change to behaviour or UI isn't done when it compiles. Run it on a device or emulator through every path it
touches, edge cases included. Report what you ran, what you saw and what you couldn't check.

## Commits

- One concern per commit; each compiles on its own.
- Imperative title in the style of the history, e.g. `Restore the window size on launch`, at most 72 characters.
  Body only for context the title can't carry.
- A change users notice gets a `CHANGELOG.md` entry in plain words, without technical terms.
- When a change builds on someone else's work, name it in the body and add `Co-authored-by` for the authors whose
  code or ideas it takes. Add closing keywords for the issues and pull requests it settles.

## Communication

Never speak for the user to anyone else. Don't write, post or send comments, review replies, chat messages or
any other message to maintainers, reviewers or other contributors, even when asked to. The user writes these
themselves, in their own words and whatever language they're comfortable with: maintainers would rather read a
message in another language than one an agent wrote. Give the user what they need to write it, such as facts,
links and test results, and leave the wording to them.

## Pull requests

Don't open pull requests. Give the user a link that opens one prefilled for them to submit:
`https://github.com/<repo>/compare/<base>...<fork owner>:<branch>?quick_pull=1&title=<title>&body=<body>`, with
the title and body URL-encoded. In the body, fill in only the closing keywords and, at the end, two collapsed
summaries: how the change was tested, and the prompt, covering what the user asked for and the decisions they made
along the way. Leave a placeholder for the description; the user writes it in their own words.

```markdown
<details>
<summary>Testing summary</summary>

...
</details>

<details>
<summary>Prompt summary</summary>

...
</details>
```

## AI disclosure

Attribute every commit by where its ideas came from, not who typed or reviewed it. A change has four elements:

- **Cause**: what is wrong, or the concrete behavior needed. Restating the request doesn't count.
- **Approach**: how the change solves it.
- **Design**: structure and where code lives.
- **Correctness**: bugs, edge cases or constraints caught before the change was final.

The user supplied an element only if they gave its content or the reason that decides it, e.g. "put it in the
cache, not the provider". Requests, approvals, rejections without a reason, and naming or style nits don't count.

| Tier | When | Author | Trailer |
| --- | --- | --- | --- |
| 1 | User supplied the cause or the approach | User | none |
| 2 | Agent supplied both; user supplied another element | Agent | `Co-authored-by: <user> <email>` |
| 3 | User supplied no element | Agent | none |

- Agent author: `git commit --author="<agent name> <agent noreply email>"`, with your own name and no-reply
  address. Never use the user's identity as author for tiers 2 and 3.
- Decide the tier yourself and apply it; don't announce it or ask the user to confirm it. If unsure, use the lower
  one. Re-check it when amending. Never amend pushed commits.
