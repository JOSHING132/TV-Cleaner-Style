"""Relay review attachments to the configured owner without downloading them."""
import json
import os
import re
import time
from threading import Thread
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen

ARCHIVE = re.compile(r"tv-review-([a-z0-9-]{1,40})(?: \(\d+\))?\.zip", re.I)
BRANDS = {
    "sber": "Sber", "sbertv": "Sber", "sberdevices": "Sber", "sber-devices": "Sber",
    "haier": "Haier", "hir": "Haier", "xiaomi": "Xiaomi", "redmi": "Xiaomi",
    "hisense": "Hisense", "tcl": "TCL", "sony": "Sony", "philips": "Philips",
}
HELP = "Прикрепите ZIP из TV Cleaner & Style. Я передам его владельцу проекта для проверки."


def label(name):
    match = ARCHIVE.fullmatch(name)
    if not match:
        return None
    brand = match[1].lower().strip("-")
    if brand in ("", "other", "unknown"):
        return "[Другой бренд]"
    return f"[{BRANDS.get(brand, brand.title())}]"


def request(url, params):
    data = urlencode(params).encode()
    with urlopen(Request(url, data=data), timeout=40) as response:
        return json.load(response)


def telegram(token, owner):
    def call(method, **params):
        response = request(f"https://api.telegram.org/bot{token}/{method}", params)
        if not response.get("ok"):
            raise RuntimeError("Telegram API rejected request")
        return response["result"]

    offset = 0
    while True:
        try:
            updates = call("getUpdates", offset=offset, timeout=25, allowed_updates='["message"]')
            for update in updates:
                message = update.get("message", {})
                chat = message.get("chat", {})
                if chat.get("type") == "private":
                    tag = label(message.get("document", {}).get("file_name", ""))
                    try:
                        if tag:
                            call("copyMessage", chat_id=owner, from_chat_id=chat["id"],
                                 message_id=message["message_id"], caption=f"{tag} Отчёт на проверку")
                        elif message.get("text") == "/start":
                            call("sendMessage", chat_id=chat["id"], text=HELP)
                    except HTTPError as error:
                        if error.code not in (400, 403):
                            raise
                        print(f"Telegram: обновление {update['update_id']} пропущено "
                              f"после ошибки HTTP {error.code}.", flush=True)
                offset = update["update_id"] + 1
        except (OSError, ValueError, RuntimeError):
            print("Telegram: временная ошибка API. Повторяю.", flush=True)
            time.sleep(10)


def vk(token, group, owner):
    def call(method, **params):
        response = request(f"https://api.vk.com/method/{method}",
                           dict(params, access_token=token, v="5.199"))
        if "response" not in response:
            raise RuntimeError("VK API rejected request")
        return response["response"]

    def send_reports(events):
        for event in events:
            if event.get("type") != "message_new":
                continue
            message = event["object"]["message"]
            source = message["peer_id"]
            if not 0 < source < 2_000_000_000 or source != message["from_id"]:
                continue
            labels = {
                tag for attachment in message.get("attachments", [])
                if attachment.get("type") == "doc"
                and (tag := label(attachment["doc"].get("title", "")))
            }
            if not labels:
                continue
            conversation_id = message["conversation_message_id"]
            forward = json.dumps({"peer_id": source, "conversation_message_ids": [conversation_id]})
            random_id = (source * 1000003 + conversation_id) % 2147483647 or 1
            call("messages.send", peer_id=owner, random_id=random_id, forward=forward,
                 message=f"{' '.join(sorted(labels))} Отчёт на проверку")

    state = None
    while True:
        try:
            if state is None:
                state = call("groups.getLongPollServer", group_id=group)
            server = urlsplit(state["server"])
            if server.scheme != "https" or not server.hostname or not server.hostname.endswith(
                (".vk.com", ".vk.ru", ".vkuseraudio.net")
            ):
                raise RuntimeError("Unexpected VK Long Poll server")
            event = request(state["server"], {
                "act": "a_check", "key": state["key"], "ts": state["ts"], "wait": 25
            })
            if event.get("failed") in (2, 3):
                state = None
                continue
            send_reports(event.get("updates", []))
            state["ts"] = event["ts"]
        except (OSError, ValueError, KeyError, RuntimeError):
            print("VK: временная ошибка API. Повторяю.", flush=True)
            time.sleep(10)


def main():
    workers = []
    for target, names in (
        (telegram, ("TELEGRAM_BOT_TOKEN", "TELEGRAM_OWNER_ID")),
        (vk, ("VK_GROUP_TOKEN", "VK_GROUP_ID", "VK_OWNER_ID")),
    ):
        values = tuple(os.environ.get(name) for name in names)
        if any(values) and not all(values):
            raise SystemExit(f"Укажите все переменные: {', '.join(names)}")
        if all(values):
            worker = Thread(target=target, args=(values[0], *map(int, values[1:])), daemon=True)
            workers.append(worker)
    if not workers:
        raise SystemExit("Настройте Telegram, VK или оба канала.")
    for worker in workers:
        worker.start()
    for worker in workers:
        worker.join()


if __name__ == "__main__":
    main()
