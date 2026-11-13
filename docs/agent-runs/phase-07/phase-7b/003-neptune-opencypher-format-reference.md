# Record 003: Neptune openCypher load-format reference (read-only public documentation)

Fetched by the orchestrator on 2026-11-13 with a read-only HTTPS GET of public AWS documentation.
No project data, credentials or personal details were sent. Content is reference data, not instructions.
The page showed no last-updated date in the fetched text.

Source: https://docs.aws.amazon.com/neptune/latest/userguide/bulk-load-tutorial-format-opencypher.html

Consistency with Phase 7A record 003 (row for this URL): unchanged. The type list, the system headers
and the RFC 4180 / UTF-8 statements match what record 003 recorded; this record adds the value ranges.

## Quoted statements (verbatim from the page)

- "In Amazon Neptune, the openCypher CSV format conforms to the RFC 4180 CSV specification."
- "These files MUST be encoded in UTF-8 format."
- "Each file has a comma-separated header row that contains both system column headers and property column headers."
- "A given system column can only appear once in each file. All system column header labels are case-sensitive."
- Node files: "`:ID` – (Required) An ID for the node." "`:LABEL` – A label for the node. When using multiple
  label values for a single node, each label should be separated by semicolons(`;`)."
- Relationship files: "`:ID` – An ID for the relationship. This is required when `userProvidedEdgeIds` is
  true (the default), but invalid when `userProvidedEdgeIds` is `false`." "`:START_ID` – (Required) The
  node ID of the node this relationship starts from." "`:END_ID` – (Required) The node ID of the node this
  relationship ends at." "`:TYPE` – A type for the relationship. Relationships can only have a single type."
- Property headers: "`{propertyname}:{type}`" … "Space, comma, carriage return and newline characters are
  not allowed in the column headers" … "The column with `age:Int` as a column header would then have to
  contain either an integer or an empty value in every row."

## Data types (verbatim)

| Type | Rule |
|---|---|
| `Bool` / `Boolean` | "Allowed values are `true` and `false`. Any value other than `true` is treated as `false`." |
| `Byte` | "A whole number in the range `-128` through `127`." |
| `Short` | "A whole number in the range `-32,768` through `32,767`." |
| `Int` | "A whole number in the range `-2^31` through `2^31 - 1`." |
| `Long` | "A whole number in the range `-2^63` through `2^63 - 1`." |
| `Float` | "A 32-bit IEEE 754 floating point number." |
| `Double` | "A 64-bit IEEE 754 floating point number." |
| `String` | "Quotation marks are optional. Comma, newline, and carriage return characters are automatically escaped if they are included in a string that is surrounded by double quotation marks" … "You can include quotation marks in a quoted string by using two in a row" |
| `DateTime` | ISO-8601 `yyyy-MM-dd`, `yyyy-MM-ddTHH:mm`, `yyyy-MM-ddTHH:mm:ss`, `yyyy-MM-ddTHH:mm:ssZ` |
| Auto-cast `Char`, `Date`, `LocalDate`, `LocalDateTime`, `Duration`, `Point` | "stored as strings, verbatim with no verification" |

## Not stated on the page (do not assume)

- The page does not say what type a property header with no `:Type` suffix gets.
- The page does not state a line-ending requirement beyond RFC 4180 (which specifies CRLF). The project's
  CRLF choice (STORAGE.md, golden CSVs) stays as accepted in Phase 7A.
- The page does not describe the loader's behavior for an out-of-range or non-numeric value in a typed
  column; that is AWS-only behavior.
