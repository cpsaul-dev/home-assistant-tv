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
  assert a.events==[{"message":"Prueba"}] and b.events==[]
  a.subscriptions[1]()
  await broker.publish(a.user.id,"Prueba")
  await asyncio.sleep(.2)
  assert len(a.events)==1 and not b.events
  async def fake(op,user,**args):
   assert set(args)=={"notice"}
   return {"sent":1}
  broker.push.request=fake
  await broker.push.notify(a.user.id,"solo A")
  notice=next(iter(broker.push.pending))
  assert broker.push.lookup(b.user.id,notice) is None
  assert broker.push.lookup(a.user.id,notice)=="solo A"
  broker.push.pending[notice]=(0,a.user.id,"expired")
  assert broker.push.lookup(a.user.id,notice) is None
  print("ISOLATION AND DELIVERY PASS")
 finally:
  await hass.async_stop(force=True)
asyncio.run(test())
