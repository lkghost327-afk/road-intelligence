import socket
import threading
import sys

LOCAL_HOST = "0.0.0.0"
LOCAL_PORT = 8088
REMOTE_HOST = "fd7a:115c:a1e0::8001:5fe1"
REMOTE_PORT = 8088

def forward(src, dst):
    try:
        while True:
            data = src.recv(65536)
            if not data:
                break
            dst.sendall(data)
    except Exception:
        pass
    finally:
        try:
            src.close()
        except Exception:
            pass
        try:
            dst.close()
        except Exception:
            pass

def handle_client(client_socket):
    try:
        # Resolve IPv6 or IPv4 for remote
        addrinfo = socket.getaddrinfo(REMOTE_HOST, REMOTE_PORT, socket.AF_UNSPEC, socket.SOCK_STREAM)
        family, socktype, proto, _, sockaddr = addrinfo[0]
        remote_socket = socket.socket(family, socktype, proto)
        remote_socket.connect(sockaddr)

        t1 = threading.Thread(target=forward, args=(client_socket, remote_socket), daemon=True)
        t2 = threading.Thread(target=forward, args=(remote_socket, client_socket), daemon=True)
        t1.start()
        t2.start()
    except Exception as e:
        client_socket.close()

def main():
    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind((LOCAL_HOST, LOCAL_PORT))
    server.listen(128)
    print(f"Staging relay listening on {LOCAL_HOST}:{LOCAL_PORT} -> [{REMOTE_HOST}]:{REMOTE_PORT}")
    sys.stdout.flush()

    while True:
        client_sock, _ = server.accept()
        t = threading.Thread(target=handle_client, args=(client_sock,), daemon=True)
        t.start()

if __name__ == "__main__":
    main()
