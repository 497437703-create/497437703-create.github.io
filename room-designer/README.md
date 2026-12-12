# Room Designer prototype

Local 5-step meeting-room planner modelled on the public Huddly Room Designer Lenovo partner flow:

`https://roomdesigner.huddly.com/?partner=lenovo#size`

## Open it

Serve this folder (modules need HTTP, not `file://`):

```bash
python3 -m http.server 4173 --bind 127.0.0.1
```

Then open:

- http://127.0.0.1:4173/?partner=lenovo#size — size step, Lenovo ranking
- http://127.0.0.1:4173/?partner=lenovo#space — space type
- http://127.0.0.1:4173/?partner=lenovo#design — 3D room

## What it does

1. Space type (huddle → all-hands)
2. Width / depth / people / furniture, live plan
3. Meeting platform
4. Ecosystem bundle (Lenovo ThinkSmart first when `partner=lenovo`)
5. 3D room: orbit, plan/cables, drag cameras, tap a person to speak, bill of materials

This is an independent prototype. It does not send quotes or leads.
