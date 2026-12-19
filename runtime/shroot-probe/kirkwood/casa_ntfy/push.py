"""Authenticated device registration and short-lived per-account notices."""
import asyncio
import json
import os
import re
import secrets
import time
from homeassistant.components.http import HomeAssistantView, KEY_HASS_USER

class Push:
    def __init__(self):
        self.pending = {}
        self.socket = os.getenv("CASA_FCM")

    async def request(self, op, user, **data):
        if not self.socket:
            return {}
        raw = json.dumps(dict(op=op, user=user, **data)).encode()
        async with asyncio.timeout(30 if op == "send" else 5):
            reader, writer = await asyncio.open_unix_connection("\0"+self.socket)
            try:
                writer.write(len(raw).to_bytes(4,"big")+raw)
                await writer.drain()
                return json.loads(await reader.read())
            finally:
                writer.close()
                await writer.wait_closed()

    def prune(self):
        now=time.monotonic()
        self.pending={k:v for k,v in self.pending.items() if v[0] > now}

    async def notify(self,user,text):
        self.prune()
        if len(self.pending)>=256:
            del self.pending[next(iter(self.pending))]
        notice=secrets.token_hex(24)
        self.pending[notice]=(time.monotonic()+90,user,text)
        urgent = isinstance(text,dict) and ("bell" in text or text.get("data",{}).get("priority",3)>=4)
        result=await self.request("send",user,notice=notice,urgent=urgent)
        if not result.get("sent"):
            self.pending.pop(notice,None)
        return result

    def lookup(self,user,notice):
        self.prune()
        entry=self.pending.get(notice)
        return entry[2] if entry and entry[1]==user else None

class Mobile(HomeAssistantView):
    url="/api/casa_ntfy/mobile"
    name="api:casa_ntfy:mobile"
    requires_auth=True

    def __init__(self, push):
        self.push=push

    async def post(self,request):
        user=request[KEY_HASS_USER].id
        try:
            body=await request.json()
            if "bell" in body:
                await self.push.bells.bind(request[KEY_HASS_USER],body["device"],body["bell"],
                                           body.get("channel"),body.get("probe"))
                return self.json({"ok":True})
            if "notice" in body:
                text=self.push.lookup(user,body["notice"])
                if isinstance(text,dict):
                    return self.json(text)
                return self.json({"message":text}) if text else self.json({},status_code=404)
            device,token=body["device"],body["token"]
            if not re.fullmatch("[a-f0-9-]{36}",device) or not re.fullmatch("[a-zA-Z0-9_:.=-]{0,4096}",token):
                raise ValueError()
            reply=await self.push.request("register",user,device=device,token=token)
            return self.json({"ok":bool(reply.get("ok"))})
        except (TypeError,KeyError,ValueError,OSError):
            return self.json({},status_code=400)
