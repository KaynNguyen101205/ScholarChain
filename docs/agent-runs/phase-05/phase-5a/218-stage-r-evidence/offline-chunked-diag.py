import socket, http.client, time, sys, importlib.util, threading
spec = importlib.util.spec_from_file_location("tr", sys.argv[1]); tr = importlib.util.module_from_spec(spec); spec.loader.exec_module(tr)
body = b'{"meta":{"count":1},"results":[]}'
def resp(chunked):
    if chunked:
        return (b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nTransfer-Encoding: chunked\r\n\r\n"
                + hex(len(body))[2:].encode() + b"\r\n" + body + b"\r\n0\r\n\r\n")
    return b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: %d\r\n\r\n" % len(body) + body
for chunked in (False, True):
    a, b = socket.socketpair()
    b.sendall(resp(chunked)); b.close()
    ds = tr.DeadlineSocket(a, time.monotonic() + 30, 10, time.monotonic)
    r = http.client.HTTPResponse(ds, method="GET"); r.begin()
    out = b""
    try:
        while True:
            ds.settimeout(5)
            c = r.read1(65536)
            if not c: break
            out += c
        print("chunked" if chunked else "content-length", "-> OK", len(out), "bytes")
    except Exception as e:
        print("chunked" if chunked else "content-length", "->", type(e).__name__, isinstance(e, OSError), e)
