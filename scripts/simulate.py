#!/usr/bin/env python3
"""
Tomato Live simulator: creates 100 moving riders and 200 orders via /api/eval/actors.
Usage:
  BASE_URL=https://tomato-live-pxsj.onrender.com python scripts/simulate.py
"""
import os, json, uuid, random, urllib.request

BASE = os.getenv("BASE_URL", "http://localhost:8080").rstrip("/")
NUM_RIDERS = int(os.getenv("RIDERS", "100"))
NUM_ORDERS = int(os.getenv("ORDERS", "200"))

def req(method, path, body=None, token=None, headers=None):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    h = {"Content-Type": "application/json"}
    if token:
        h["Authorization"] = f"Bearer {token}"
    if headers:
        h.update(headers)
    r = urllib.request.Request(f"{BASE}{path}", data=data, headers=h, method=method)
    with urllib.request.urlopen(r, timeout=15) as resp:
        return json.loads(resp.read().decode("utf-8"))

def main():
    print(f"Bootstrapping {NUM_RIDERS} riders, 5 restaurants, 10 customers on {BASE}...")
    actors = req("POST", "/api/eval/actors", {
        "riders": NUM_RIDERS,
        "restaurants": 5,
        "customers": 10,
        "near": {"lat": 12.9716, "lng": 77.5946},
        "rider_capacity": 2,
    })
    riders = actors.get("riders", [])
    restaurants = actors.get("restaurants", [])
    customers = actors.get("customers", [])

    # Ping moving rider locations
    for r in riders:
        lat = 12.9716 + random.uniform(-0.02, 0.02)
        lng = 77.5946 + random.uniform(-0.02, 0.02)
        req("POST", f"/api/riders/{r['id']}/location", {"lat": lat, "lng": lng}, token=r["token"])
    print(f"Updated {len(riders)} rider locations.")

    # Create orders
    created = 0
    for i in range(NUM_ORDERS):
        c = customers[i % len(customers)]
        rest = restaurants[i % len(restaurants)]
        req("POST", "/api/orders",
            {"restaurant_id": rest["id"], "total": random.randint(150, 800)},
            token=c["token"],
            headers={"Idempotency-Key": str(uuid.uuid4())})
        created += 1
    print(f"Created {created} orders.")

if __name__ == "__main__":
    main()