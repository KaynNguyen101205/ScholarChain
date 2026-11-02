Phase 3E supplement: two authorized HTTPS HEAD requests (metadata only), run by the orchestrator.
Tool: curl 8.5.0 (existing). Flags per request: --head --silent --show-error --proto =https
--tlsv1.2 --max-redirs 0 --connect-timeout 10 --max-time 30 --dump-header <file> --output /dev/null.
Certificate verification was left at curl's default (enabled); no -k/--insecure. No retries, no GET,
redirects not followed. Requests were sequential, one attempt each. Exact command lines, UTC start and
end times and exit codes are in the *.meta.txt files; stderr (empty) in *.stderr.txt.
Headers are in *.headers.redacted.txt. The only change from the raw header dumps is that the VALUES of
the two Set-Cookie headers (XSRF-TOKEN, drops_session) on the .md5 response were replaced with
[REDACTED-by-orchestrator]; cookie names and attributes are kept. The cookies were not stored or reused.
The raw dumps stayed in the session scratchpad.
A HEAD response carries no body, so these requests do not verify body contents or any checksum.
