"""Exercise the actual Vite bundle, public proxy and partner snapshots on disposable CI."""
import json
import os
from playwright.sync_api import sync_playwright
from demo import key, sql, wait

assert os.getenv("GITHUB_ACTIONS") == "true"
with sync_playwright() as pw:
    browser = pw.chromium.launch(channel="chrome", headless=True)
    page = browser.new_page()
    page.on("pageerror", lambda e: print("Storefront error", str(e)[:160]))
    base = "http://localhost:8080"
    page.on("response", lambda r: print("Storefront HTTP",r.status,r.request.method,flush=True)
            if "/gateway/" in r.url else None)
    shop=page.request.get(base+"/gateway/api/public/storefronts/demo")
    assert shop.status==200, shop.status
    assert any(p["id"]==2 and p["stockQuantity"]>0 for p in shop.json()["products"])
    page.goto(base + "/store/demo/products/product-2")
    assert page.locator("html").get_attribute("lang") == "en"
    assert page.locator("html").get_attribute("dir") == "ltr"
    page.locator(".sf-product-add").click()
    page.wait_for_function("() => Object.keys(localStorage).some(k => k.startsWith('storefront-cart') && localStorage[k].includes('productId'))")
    page.goto(base + "/store/demo/checkout")
    for field, value in dict(name="Test buyer", phone="+12025550123", city="Example",
                             area="West", address="Test address").items():
        page.locator(f'input[name="{field}"]').fill(value)
    with page.expect_request("**/api/public/storefronts/demo/orders") as pending:
        page.get_by_text("Place test order").click()
    request = pending.value
    page.get_by_text("CONFIRMED", exact=True).wait_for(timeout=90000)
    headers = request.all_headers()
    op = headers["idempotency-key"]
    url = request.url + "/" + op
    assert page.request.get(url, headers={"X-Checkout-Token": key()}).status == 404
    assert page.request.get(url.replace("/demo/","/second/"), headers={
        "X-Checkout-Token": headers["x-checkout-token"]}).status == 404
    assert page.request.get(base+"/gateway/api/v1/orders").status == 404
    assert page.request.post(request.url, data=request.post_data, headers={
        "content-type":"application/json","Idempotency-Key":op,
        "X-Checkout-Token":headers["x-checkout-token"]}).status in (201,202)
    for service in ("erp","shipping"):
        wait(service+" snapshot",lambda: sql(service,
            f"select state from partner_exports where reference='{op}'")=="READY")
        items=json.loads(sql(service,f"select items from partner_exports where reference='{op}'"))
        assert items[0]["productId"]==2 and items[0]["price"]==5.5
    assert "Test buyer" not in sql("orders",f"select payload from event_outbox where correlation_id='{op}'")
    browser.close()
    print("PASS: browser checkout, receipt isolation, replay and export snapshots")
