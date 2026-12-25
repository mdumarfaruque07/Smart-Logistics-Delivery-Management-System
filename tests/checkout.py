"""Exercise the HTTP API against a disposable, freshly seeded demo stack."""
from concurrent.futures import ThreadPoolExecutor
from http.cookiejar import CookieJar
from os import environ
from time import monotonic, sleep
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import HTTPCookieProcessor, Request, build_opener
import json

BASE = f"http://127.0.0.1:{int(environ['PARCELWAY_PORT'])}/api"
PASSWORD = environ["DEMO_PASSWORD"]


class Client:
    def __init__(self, name, register=False):
        self.http = build_opener(HTTPCookieProcessor(CookieJar()))
        credentials = {"email": name + "@parcelway.test", "password": PASSWORD}
        if register:
            self.call("/auth/register", "POST", credentials, expected=201)
        self.call("/auth/login", "POST", credentials, expected=204)

    def call(self, path, method="GET", body=None, key=None, expected=200):
        headers = {}
        data = None
        if method != "GET":
            headers["X-CSRF-TOKEN"] = self.call("/auth/csrf")["token"]
            if path == "/auth/login":
                data = urlencode(body).encode()
            elif body is not None:
                headers["Content-Type"] = "application/json"
                data = json.dumps(body).encode()
        if key:
            headers["Idempotency-Key"] = key
        try:
            response = self.http.open(Request(BASE + path, data, headers, method=method), timeout=10)
        except HTTPError as error:
            response = error
        with response:
            allowed = expected if isinstance(expected, tuple) else (expected,)
            assert response.status in allowed, (method, path, response.status, expected)
            if response.status >= 400:
                return None
            raw = response.read()
            return json.loads(raw) if raw else None


def parallel(*tasks):
    with ThreadPoolExecutor(max_workers=len(tasks)) as pool:
        futures = [pool.submit(task) for task in tasks]
        return [future.result() for future in futures]


def run():
    admin = Client("admin")
    assert admin.call("/admin/analytics")["totals"]["total"] == 0, "Use a fresh test volume"
    customer, retry = Client("customer"), Client("customer")
    partner, other = Client("partner"), Client("second", register=True)
    customer.call("/admin/inventory", expected=403)
    partner.call("/orders", expected=403)
    route = "/routes?from=Central&to=Lake"
    assert customer.call(route)["metres"] == 3400
    assert customer.call(route)["stops"][-1]["node"] == "Lake"
    customer.call("/routes?from=Central&to=Island", expected=404)
    print("PASS: registration, roles and routing")

    stock = "/warehouses/1/inventory/PW-NOTE"
    def available():
        return admin.call(stock)["availableQuantity"]

    # Island is disconnected, keeping these orders pending during the race.
    cart = {"deliveryAddress": "1 Test Lane", "destinationNode": "Island",
            "items": [{"sku": "PW-NOTE", "quantity": 20}, {"sku": "PW-BAG", "quantity": 2}]}
    assert available() == 20
    first, second = parallel(
        lambda: customer.call("/orders", "POST", cart, "retry", 201),
        lambda: retry.call("/orders", "POST", cart, "retry", 201))
    assert first == second and available() == 0
    customer.call("/orders", "POST", {**cart, "priority": "EXPRESS"}, "retry", 409)
    cancel = f"/orders/{first['orderId']}/cancel"
    other.call(cancel, "POST", expected=404)
    partner.call(cancel, "POST", expected=403)
    parallel(lambda: customer.call(cancel, "POST", expected=204),
             lambda: retry.call(cancel, "POST", expected=204))
    assert available() == 20
    assert admin.call("/warehouses/1/inventory/PW-BAG")["availableQuantity"] == 20
    print("PASS: concurrent checkout retry, ownership, exactly-once stock return")

    results = parallel(lambda: customer.call("/orders", "POST", cart, "race", (201, 409)),
                       lambda: other.call("/orders", "POST", cart, "race", (201, 409)))
    assert results.count(None) == 1 and available() == 0
    for client, order in zip((customer, other), results):
        if order:
            client.call(f"/orders/{order['orderId']}/cancel", "POST", expected=204)
    assert available() == 20
    print("PASS: competing customers cannot oversell")

    def assigned(key):
        order = customer.call("/orders", "POST", {**cart, "destinationNode": "Lake"}, key, 201)
        path = f"/orders/{order['orderId']}"
        deadline = monotonic() + 20
        while monotonic() < deadline:
            trip = customer.call(path + "/tracking")
            if trip["status"] == "ASSIGNED":
                assert trip["route"]["totalMetres"] == 4600
                assert partner.call("/partners/me/assignment")["orderId"] == order["orderId"]
                return path
            sleep(0.25)
        raise AssertionError("No assignment before timeout")

    path = assigned("before-pickup")
    customer.call(path + "/cancel", "POST", expected=204)
    assert customer.call(path + "/tracking")["route"] is None and available() == 20
    partner.call("/partners/me/assignment", expected=404)
    path = assigned("complete")
    other.call(path + "/tracking", expected=404)
    status = "/partners/me" + path + "/status"
    partner.call(status, "PATCH", {"status": "OUT_FOR_DELIVERY"}, expected=204)
    customer.call(path + "/cancel", "POST", expected=409)
    partner.call(status, "PATCH", {"status": "DELIVERED"}, expected=204)
    assert customer.call(path + "/tracking")["status"] == "DELIVERED"
    assert partner.call("/partners/me/location")["node"] == "Lake"
    assert available() == 0
    assert admin.call("/admin/analytics")["totals"] == {
        "total": 4, "pending": 0, "active": 0, "delivered": 1}
    print("PASS: dispatch, release, reassignment, pickup, delivery and analytics")


if __name__ == "__main__":
    run()
