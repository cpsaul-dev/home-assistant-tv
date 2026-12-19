import asyncio,os
from homeassistant.core import HomeAssistant
from homeassistant.setup import async_setup_component
from homeassistant.core import Context
from custom_components.casa_ntfy import subscribe
from types import SimpleNamespace
class Client:
 def __init__(self,id):
  self.user=SimpleNamespace(id=id)
  self.subscriptions={}
  self.events=[]
 def send_result(self,id): pass
 def send_event(self,id,event): self.events.append(event)
async def test():
 hass=HomeAssistant("/config")
 from homeassistant import loader,bootstrap
 loader.async_setup(hass)
 hass.config.skip_pip=True
 try:
  cfg={"http":{"server_port":19172,"server_host":["127.0.0.1"]},"casa_ntfy":{}}
  assert await bootstrap.async_from_config_dict(cfg,hass)
  broker=hass.data['casa_ntfy']
  for _ in range(50):
   if broker.online:break
   await asyncio.sleep(.1)
  assert broker.online
  a,b=Client('a'*32),Client('b'*32)
  for c in (a,b):subscribe(hass,c,{"id":1,"type":"casa_ntfy/subscribe"})
  await hass.services.async_call("casa_ntfy","send",{"user_id":a.user.id,"message":"Prueba"},blocking=True)
  await asyncio.sleep(.3)
  assert a.events==[{"message":"Prueba","title":"","data":{"priority":3,"actions":[]}}] and b.events==[]
  a.subscriptions[1]()
  await broker.publish(a.user.id,"Prueba")
  await asyncio.sleep(.2)
  assert len(a.events)==1 and not b.events
  from homeassistant.helpers import entity_registry as er
  from homeassistant.auth.const import GROUP_ID_ADMIN
  from datetime import datetime,UTC,timedelta
  user=await hass.auth.async_create_user("lab",group_ids=[GROUP_ID_ADMIN])
  c=Client(user.id)
  subscribe(hass,c,{"id":2,"type":"casa_ntfy/subscribe"})
  entity=er.async_get(hass).async_get_or_create("event","ring","lab").entity_id
  link=broker.push.bells
  device="a"*36
  await link.bind(user,device,entity,"ntfy","b"*36)
  await asyncio.sleep(.2)
  assert len(c.events)==1 and c.events[0]["probe"]=="b"*36
  now=datetime.now(UTC)
  for delta,kind in [(-120,"ding"),(-1,"motion"),(0,"ding"),(0,"ding")]:
   hass.states.async_set(entity,(now+timedelta(seconds=delta)).isoformat(),{"event_type":kind})
   await asyncio.sleep(.2)
  assert len(c.events)==2 and c.events[1]["bell"]==entity and "at" in c.events[1]
  assert not b.events
  await link.bind(user,device,"","off","")
  hass.states.async_set(entity,(now+timedelta(seconds=1)).isoformat(),{"event_type":"ring"})
  await asyncio.sleep(.2)
  assert len(c.events)==2
  print("BELL PASS")
  async def fake(op,user,**args):
   assert set(args)=={"notice","urgent"}
   assert args["urgent"] == expected_urgent
   return {"sent":1}
  expected_urgent=False
  broker.push.request=fake
  await broker.push.notify(a.user.id,"solo A")
  notice=next(iter(broker.push.pending))
  assert broker.push.lookup(b.user.id,notice) is None
  assert broker.push.lookup(a.user.id,notice)=="solo A"
  broker.push.pending[notice]=(0,a.user.id,"expired")
  assert broker.push.lookup(a.user.id,notice) is None
  expected_urgent=True
  actions=[{"action":"LAB_OK","title":"OK"}]
  for channel in ("ntfy","fcm"):
   await hass.services.async_call("casa_ntfy","send",{"user_id":user.id,"message":"Test","title":"QA",
      "channel":channel,"priority":5,"actions":actions},blocking=True)
  await asyncio.sleep(.3)
  expected={"message":"Test","title":"QA","data":{"priority":5,"actions":actions}}
  assert c.events[-1]==expected and not b.events
  assert broker.push.lookup(user.id,next(iter(broker.push.pending)))==expected
  print("ISOLATION AND DELIVERY PASS")
 finally:
  await hass.async_stop(force=True)
asyncio.run(test())
