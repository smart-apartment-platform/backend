"""ESP32 gia: dong vai bo cua tu dong qua MQTT, de chay va test he thong khi chua co phan cung.

Chay:  python3 cua_gia.py --device ESP32-FAKE01
Go Enter de gia lap mo/dong canh cua (cam bien MC-38). Ctrl+C de tat -> broker phat LWT offline.
"""
import argparse, json, socket, sys, threading, time
import paho.mqtt.client as mqtt

FW = "gia-1.0.0"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--device", default="ESP32-FAKE01")
    ap.add_argument("--host", default="localhost")
    ap.add_argument("--port", type=int, default=1883)
    ap.add_argument("--password", default="srp_door_dev")
    a = ap.parse_args()

    t_cmd = f"srp/door/{a.device}/cmd"
    t_state = f"srp/door/{a.device}/state"
    st = {"locked": True, "doorOpen": False, "lastCmd": None, "timer": None}
    lock = threading.Lock()

    def bao(c):
        c.publish(t_state, json.dumps({"online": True, "locked": st["locked"], "doorOpen": st["doorOpen"],
                                       "fw": FW, "ip": socket.gethostbyname(socket.gethostname())},
                                      separators=(",", ":")), qos=1, retain=True)

    def khoa_lai(c):
        with lock:
            st["locked"] = True
            st["timer"] = None
        print("🔒 Da KHOA lai", flush=True)
        bao(c)

    def on_connect(c, userdata, flags, reason, props):
        if reason.is_failure:
            print(f"Ket noi that bai: {reason}", flush=True); return
        print(f"Da ket noi {a.host}:{a.port} voi ma {a.device}", flush=True)
        c.subscribe(t_cmd, qos=1)
        bao(c)

    def on_message(c, userdata, msg):
        try:
            cmd = json.loads(msg.payload)
        except ValueError:
            print("Bo lenh: khong phai JSON", flush=True); return
        if time.time() > float(cmd.get("expiresAt", 0)):
            print(f"Bo lenh het han: {cmd}", flush=True); return
        if cmd.get("cmdId") == st["lastCmd"]:
            print("Bo lenh trung cmdId", flush=True); return
        hold = min(max(int(cmd.get("holdMs", 3000)), 500), 10000)
        with lock:
            st["lastCmd"] = cmd.get("cmdId")
            st["locked"] = False
            if st["timer"]:
                st["timer"].cancel()
            st["timer"] = threading.Timer(hold / 1000, khoa_lai, args=(c,))
            st["timer"].start()
        print(f"🔓 MO cua {hold} ms (cmdId {st['lastCmd']})", flush=True)
        bao(c)

    c = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=a.device)
    c.username_pw_set("srp-door", a.password)
    c.will_set(t_state, json.dumps({"online": False}, separators=(",", ":")), qos=1, retain=True)
    c.on_connect = on_connect
    c.on_message = on_message
    c.connect(a.host, a.port, keepalive=20)
    c.loop_start()
    try:
        for _ in sys.stdin:
            st["doorOpen"] = not st["doorOpen"]
            print("Canh cua:", "MO" if st["doorOpen"] else "DONG", flush=True)
            bao(c)
        # stdin het (chay nen / ong dan) -> van giu ket noi den khi bi Ctrl+C / SIGTERM.
        threading.Event().wait()
    except KeyboardInterrupt:
        pass
    finally:
        # Tat dot ngot (khong disconnect sach) de broker phat LWT dung nhu ESP32 mat dien.
        c.loop_stop()
        c._sock_close()
        if st["timer"]:
            st["timer"].cancel()  # Timer khong phai daemon -> khong huy thi tien trinh treo toi het holdMs


if __name__ == "__main__":
    main()
