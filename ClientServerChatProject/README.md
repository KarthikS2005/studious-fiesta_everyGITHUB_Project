# Multi-Protocol Client–Server Chat Application

A beginner-friendly Java Computer Networks project demonstrating:
- Client–Server architecture
- TCP socket communication
- UDP datagram communication
- Private messaging
- Application-level broadcast messaging
- Multiple clients and multithreading
- IP addresses and port numbers

## Requirements
- Java JDK 17 or newer
- Windows, Linux, or macOS
- For a two-computer demo, both computers should be on the same LAN/Wi-Fi.

## Run on Windows
1. Extract the ZIP.
2. Open Command Prompt inside the extracted folder.
3. Compile:
   `javac -d out src\ChatApp.java`
4. Run:
   `java -cp out ChatApp`

Or double-click `run.bat`.

## Run on Linux/macOS
From the extracted folder:
```bash
javac -d out src/ChatApp.java
java -cp out ChatApp
```
Or run `./run.sh`.

## Presentation demonstration
1. Run the application and choose **Start Server**.
2. Click **Start Server** in the server window.
3. Run the application again and choose **Open Client**.
4. Connect two or more clients using the server IP.
5. Select TCP on one client and UDP on another to demonstrate both.
6. To send a private message, enter the recipient's exact username and click **Send Private**.
7. To send to all clients using the same protocol, click **Broadcast**.
8. Watch the server log and connected-client list.

## Ports
- TCP server: 5000
- UDP server: 5001

Allow inbound TCP port 5000 and UDP port 5001 in the host computer's firewall if prompted.

## Two-computer setup
- Computer A: start the server.
- Find Computer A's local IPv4 address (Windows: `ipconfig`; Linux: `ip addr`; macOS: `ifconfig`).
- Computer B: open a client and enter Computer A's IPv4 address instead of `127.0.0.1`.
- Both computers must be on the same reachable network.
- Do not use `127.0.0.1` from Computer B; that address refers to Computer B itself.

## TCP vs UDP: presentation notes
**TCP** is connection-oriented and provides reliable, ordered byte-stream delivery using acknowledgements and retransmission. This is suitable for ordinary chat messages.

**UDP** is connectionless and sends independent datagrams. It has lower protocol overhead, but delivery and ordering are not guaranteed. It is useful here to demonstrate the contrast.

**Important:** HTTPS is not a transport protocol. HTTPS is HTTP secured with TLS. Traditional HTTPS commonly uses TCP; HTTP/3 uses QUIC over UDP. This project compares TCP and UDP directly.

## Broadcast clarification
The **Broadcast** button implements application-level broadcast: the server forwards a sender's message to all clients registered on the same protocol. It is not a raw IP subnet broadcast.

## Limitations / educational scope
- This is a classroom demonstration, not a secure production chat system.
- Messages are not encrypted or authenticated.
- UDP does not guarantee delivery; the UI's local "sent" line only confirms the client attempted to send.
- The TCP and UDP client lists are separate. A TCP broadcast reaches TCP-connected clients; a UDP broadcast reaches UDP-registered clients.
- Use unique usernames within each protocol group.
