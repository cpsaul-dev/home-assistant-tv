"""Export only synthetic entities from a dedicated, local Home Assistant Demo."""
import collections
import json
from pathlib import Path
import sys

allowed = {"supported_features", "device_class", "friendly_name", "unit_of_measurement",
           "brightness", "supported_color_modes", "current_position", "current_temperature",
           "temperature", "percentage", "humidity", "hvac_modes", "volume_level"}
rows = []
for state in json.load(sys.stdin):
    rows.append({"entity_id": state["entity_id"], "state": state["state"],
                 "attributes": {k: v for k, v in state["attributes"].items() if k in allowed}})
rows.sort(key=lambda row: row["entity_id"])
counts = collections.Counter(row["entity_id"].split(".")[0] for row in rows)
print(len(rows), len(counts), counts)
Path(__file__).with_name("entidades.json").write_text(json.dumps(rows,ensure_ascii=False,indent=2)+"\n")
