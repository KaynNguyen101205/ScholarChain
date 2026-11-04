# 4E step 1: orchestrator acceptance of the 4E-ER-POLICY-3 clarification, and the frozen policy

The 4E-ER-POLICY-3 report (entity-resolution-engineer) said: three LOW findings of `07` fixed, no rule changed; a scratch revert restores the approved hashes ce9ff02c… and 555de754….

**Orchestrator check, observed.** `diff` of the approved copies (taken right after `07`, session scratchpad `policy-r2/`) against the edited files shows exactly these hunks: BK:42-43 (reference and harness obligations, findings 3 and 2), BK:55 (split warning, finding 1), BK:219 (empty components kept, finding 1), BK:382-383 (two new no-value examples, finding 1), CF:41 (scope pointer, finding 3). Nothing else changed. Following the precedent of `next-slice-4e/16` ("the orchestrator accepts the edit if only [the named finding] changes"), the orchestrator accepts this clarification without another review round. code-reviewer sees the final text again at steps 4 and 8.

## Frozen step 1 policy (input to steps 2a, 2b and 3)

```text
3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad  modules/entity-resolution/policy/blocking-key-v1.md
6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca  modules/entity-resolution/policy/candidate-features-v1.md
  430 modules/entity-resolution/policy/blocking-key-v1.md
  326 modules/entity-resolution/policy/candidate-features-v1.md
  756 total
```

## The diff, verbatim

````diff
--- approved/blocking-key-v1.md
+++ modules/entity-resolution/policy/blocking-key-v1.md
@@ -39,8 +39,8 @@
 **Unicode version: 13.0** (repair order 4E-ER-POLICY-2, F1).
 - **Definition.** `blocking-key-v1` is defined by the Unicode 13.0 Character Database: the General Category of each code point, and the normalization data that NFD and NFC use (canonical decompositions, canonical combining classes, composition exclusions). This is the data of the pinned build JDK, JDK 17 (`project/versions.properties` `java=17`), whose `Character` and `java.text.Normalizer` implement Unicode 13.0. Every class, `bt` result, token, key and feature in this label means its Unicode 13.0 value, whatever tables a given implementation runs on.
 - **Core obligation (domain-engineer).** The core implementation records, with its test evidence, the JDK version it ran with and the Unicode version that JDK implements. A change of the core JDK's Unicode version needs a new label or a recorded `entity-resolution-engineer` consult. It is never a silent change of `blocking-key-v1` bytes.
-- **Reference obligation (test-engineer).** An independent implementation that uses other tables, for example Python 3.12 `unicodedata` 15.0.0, is a valid reference only for inputs where every code point has the same General Category and the same canonical decomposition in both versions. So the reference must record, for **every distinct code point it classified or normalized**, the General Category and the canonical decomposition it used. That means every code point of every string it passed to `bt` or `tokens`: the input itself, the NFD form and the final NFC form. The canonical decomposition of a code point is the NFD of the one-code-point string, written as its code point sequence. The reference also records its Unicode version.
-- **Harness obligation (test-engineer's comparing spec, which runs on the JDK; domain-engineer exposes, or the spec reads, the JDK values).** For each recorded code point, the harness asserts that the reference's General Category equals `Character.getType` on the JDK, and that the reference's canonical decomposition equals the JDK's `Normalizer` NFD of the same one-code-point string. **Any difference FAILS the gate.** The comparison never passes on a subset: it may not skip, filter or drop vectors containing a code point whose data differ. The vectors may avoid such code points only if they never contain them, and then no verdict about those code points is claimed. If the recorded set is empty or missing for an input the reference classified, the gate also fails.
+- **Reference obligation (test-engineer).** An independent implementation that uses other tables, for example Python 3.12 `unicodedata` 15.0.0, is a valid reference only for inputs where every code point has the same General Category and the same canonical decomposition in both versions. So the reference must record, for **every distinct code point it classified or normalized**, the General Category and the canonical decomposition it used. That means every code point of every string it passed to `bt` or `tokens` (the input itself, the NFD form and the final NFC form), and every code point it classified under §10 step 5 (the components of a `rootKeyText` input). The canonical decomposition of a code point is the NFD of the one-code-point string, written as its code point sequence. The reference also records its Unicode version.
+- **Harness obligation (test-engineer's comparing spec, which runs on the JDK; domain-engineer exposes, or the spec reads, the JDK values).** For each recorded code point, the harness asserts that the reference's General Category equals `Character.getType` on the JDK, and that the reference's canonical decomposition equals the JDK's `Normalizer` NFD of the same one-code-point string. **Any difference FAILS the gate.** The comparison never passes on a subset: it may not skip, filter or drop vectors containing a code point whose data differ. The vectors may avoid such code points only if they never contain them, and then no verdict about those code points is claimed. If the recorded set is empty or missing for an input the reference classified, the gate also fails. The harness does not rely on the reference's own account of which code points it touched. For every vector input, the harness derives the code points itself on the JDK: the input, plus its JDK `Normalizer` NFD and NFC forms, plus, for a `rootKeyText` input, its code points as classified under §10 step 5. It asserts that the reference's recorded set contains all of them. A missing code point FAILS the gate.
 - Unicode-version differences are carried risk R-7 (`12:420`). Under this rule they cannot change a gate verdict silently.
 
 **Classes.** A code point's class comes from its Unicode 13.0 General Category. Classify one code point at a time.
@@ -52,6 +52,7 @@
 | separator | every other category, including `Mn`, `Mc`, `Me`, `Nl`, `No`, `Pc`, `Pd`, `Ps`, `Pe`, `Pi`, `Pf`, `Po`, `Sm`, `Sc`, `Sk`, `So`, `Zs`, `Zl`, `Zp`, `Cc`, `Cf`, `Co`, `Cn` |
 
 - In Java, use `Character.getType(int codePoint)` on code points, or the `int` overloads of `Character.isLetter` and `Character.isDigit`. Never use the `char` overloads.
+- In Java and Scala (2.12 and 3), `String.split("\\|")` and Scala `split('|')` drop trailing empty strings. Python `str.split('|')` keeps them. The splits of §10 keep every empty component, so in Java or Scala use `split("\\|", -1)` or an equivalent that keeps them.
 - In Python, use `unicodedata.category`, under the reference obligation above. Never use `str.isdigit`, `str.isalpha` or `str.isalnum`.
 - NFD and NFC mean the Unicode 13.0 normalization forms: `java.text.Normalizer` on JDK 17, or `unicodedata.normalize` under the reference obligation above.
 
@@ -215,7 +216,7 @@
 3. **Splitting.**
    - For RX and WX: `keyText` starts with exactly `RX|orcid|` or `WX|doi|`, and the trailing value is the rest.
    - For RW: `keyText` must contain at least four `|`. The text before the fourth `|` gives the first four components, split at its three `|`. The trailing value is all the text after the fourth `|`.
-   - For every other family and level: split `keyText` at every `|`. The component count must equal the layout's count in the table below.
+   - For every other family and level: split `keyText` at every `|`. Empty components are kept, including leading and trailing ones, so the component count is the number of `|` plus 1. The component count must equal the layout's count in the table below.
 4. **Tag.** The first component equals the layout's tag.
 5. **Component classes.** Each component has the class the table gives it. Letter and digit are the Unicode 13.0 classes of §2.
 
@@ -378,6 +379,8 @@
 - (`RX`, 0, `RX|orcid|`): the trailing value is empty.
 - (`RW`, 0, `RW|orcid|obrien|m|v`): `orcid` is not an `NS`.
 - (`R1`, 1, `R1F|_|mary`): the family component may not be `_`.
+- (`R1`, 1, `R1F|a|b||`): there are 5 components (4 `|` plus 1, the last two empty), and the layout has 3. A split that drops trailing empty strings would wrongly see 3 and return `R1|a|b`.
+- (`W1`, 0, `W1|x|`): there are 3 components (the last one empty), and the layout has 2.
 
 Outcome examples, with `blockingMaxContextKeysPerMention = 1`: if `m` reaches R1/L2, `|K| = 2 > 1`, so it gets `CONTEXT_KEY_OVERFLOW` with `keyCount` 2 and no R1C key. With `maxKeyBytes = 20`, `w` at W1/L0 (34 bytes) gets `KEY_TOO_LONG` with `keyCount` 1. With `maxKeyBytes = 34` it keeps the key, because an equal length is allowed.
 
--- approved/candidate-features-v1.md
+++ modules/entity-resolution/policy/candidate-features-v1.md
@@ -38,7 +38,7 @@
 ### 2.2 Name, title, year and author values
 
 These come from `blocking-key-v1.md` and are not redefined here:
-- §2: the classes, `bt` and `tokens`, defined by Unicode 13.0 data. The Unicode obligations of `blocking-key-v1.md` §2 bind every feature that reads them: a reference on other tables is valid only where the comparing harness has verified each code point it used, and any difference fails the gate;
+- §2: the classes, `bt` and `tokens`, defined by Unicode 13.0 data. The Unicode obligations of `blocking-key-v1.md` §2 bind every feature that reads them: a reference on other tables is valid only where the comparing harness has verified each code point it used, with the same scope as `blocking-key-v1.md` §2 (every code point passed to `bt` or `tokens`, in input, NFD and NFC form, and every code point classified under its §10 step 5, with the set derived by the harness on the JDK), and any difference or missing code point fails the gate;
 - §3: for a name, `family`, `given`, `g1`, `i1` and the whole token list `nameTokens(bt(n))`;
 - §4: `titleTokens`;
 - §5: `FF` (first-author family) and the year.
````

## Policy choices for the human (carried to the handoff)

PC-1 to PC-22, listed in `06`. code-reviewer judged PC-1 to PC-10 and PC-12 to PC-19 "Accept" (`04`). PC-11 (title.tokenCount* counts distinct tokens) needs human confirmation. PC-20 to PC-22 were added in the repair, and the human should see them.
