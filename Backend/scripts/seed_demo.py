"""Seed the isolated demo through the same API as the frontend."""
import http.cookiejar
import json
import random
import urllib.request
import uuid

BASE = "http://127.0.0.1:18088/api/v1"
browser = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
headers = {}


def api(path, method="GET", body=None, key=None):
    request = urllib.request.Request(BASE + path, method=method, headers={
        **headers, **({"Content-Type": "application/json"} if body is not None else {}),
        **({"Idempotency-Key": str(key)} if key else {}),
    }, data=json.dumps(body).encode() if body is not None else None)
    try:
        with browser.open(request, timeout=30) as response:
            data = response.read()
            return json.loads(data) if data else None
    except urllib.error.HTTPError as error:
        raise RuntimeError(f"{method} {path}: {error.code} {error.read().decode()}") from None


def login(username, password):
    global browser, headers
    browser = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    headers = {}
    csrf = api("/auth/csrf")
    headers[csrf["headerName"]] = csrf["token"]
    token = api("/auth/login", "POST", {"username": username, "password": password})
    headers = {"Authorization": "Bearer " + token["accessToken"]}


login("admin", "Admin@123-Demo")


def listed(endpoint):
    page = 0
    while True:
        result = api(f"/{endpoint}?size=100&page={page}")
        if isinstance(result, list):
            yield from result
            return
        items = result["items"]
        yield from items
        if len(items) < 100:
            return
        page += 1


def ensure(endpoint, field, body, known):
    return known.get(body[field]) or api("/" + endpoint, "POST", body)


def index(endpoint, field):
    return {item[field]: item for item in listed(endpoint)}


rng = random.Random(1707)
users = index("users", "username")
for number in range(104):
    if number < 4:
        username = "cashier01" if number == 0 else f"dealer{number:02}"
        password = "Cashier@123-Demo" if number == 0 else "Dealer@123-Demo"
        name = f"Nhân viên Demo {number+1}"
        role = "CASHIER"
    else:
        username = f"player{number-3:03}"
        password = "Player@123-Demo"
        name = " ".join([rng.choice(["Nguyễn", "Trần", "Lê", "Phạm", "Võ", "Đặng"]),
                         rng.choice(["Minh", "Thanh", "Gia", "Ngọc", "Đức", "Thảo"]),
                         rng.choice(["Anh", "Bình", "Châu", "Duy", "Hà", "Khang", "Linh", "Quân", "Vy"])])
        role = "PLAYER"
    user = ensure("users", "username", dict(username=username, password=password, fullName=name,
                  email=username+"@example.test", phone="", role=role), users)
    if number >= 101 and user.get("active"):
        api(f"/users/{user['id']}/status", "PUT", {"active": False})
print("105 demo accounts ready", flush=True)

catalog = {
    "COFFEE": [("Cà phê đen",25),("Cà phê sữa",30),("Bạc xỉu",35),("Cappuccino",45),("Latte",45)],
    "COLD_BEV": [("Coca-Cola",20),("Pepsi",20),("7Up",20),("Red Bull",25),("Nước suối",10)],
    "TEA": [("Trà đào",35),("Trà chanh",25),("Trà vải",35),("Nước cam",40),("Nước ép ổi",35)],
    "FOOD": [("Mì bò",45),("Cơm chiên",50),("Khoai tây chiên",35),("Xúc xích",25),("Bánh mì",30)],
}
products = index("products", "code")
for category, entries in catalog.items():
    for position, (name, price) in enumerate(entries, 1):
        code = f"D-{category}-{position}"
        product = ensure("products", "code", dict(code=code, name=name, category=category,
                         price=price*1000, available=position != 5, trackInventory=position != 4), products)
        if position in (1, 2):
            api("/inventory/receipts", "POST", dict(productId=product["id"], quantity=300 if position == 1 else 3,
                reason="Tồn đầu demo"), uuid.uuid5(uuid.NAMESPACE_URL, "pjpoker-demo/stock/"+code))
tables = index("tables", "label")
for number in range(1, 4):
    table = ensure("tables", "label", dict(label=f"TABLE-{number:02}", capacity=9), tables)
    if number == 3 and table["active"]:
        api(f"/tables/{table['id']}", "PATCH", {"active": False})

templates = index("tournament-templates", "code")
names = ["Morning Turbo", "Daily Deepstack", "Afternoon Classic", "Evening Turbo",
         "Night Deepstack", "Weekend Special", "Sunday Championship", "Mini Tournament"]
for i, name in enumerate(names, 1):
    level = 8 + 2*i
    stages = [
        dict(id="l1",stageType="LEVEL",level=1,durationMinutes=level,smallBlind=50,bigBlind=100,ante=0),
        dict(id="l2",stageType="LEVEL",level=2,durationMinutes=level,smallBlind=100,bigBlind=200,ante=25),
        dict(id="br",stageType="BREAK",durationMinutes=5+i,smallBlind=0,bigBlind=0,ante=0,label="Break"),
        dict(id="l3",stageType="LEVEL",level=3,durationMinutes=level,smallBlind=150,bigBlind=300,ante=50),
    ]
    template = ensure("tournament-templates", "code", dict(code=f"DEMO{i:02}", name=name,
        configuration=dict(buyInPoints=100,maxPlayers=27,structure=dict(startingChips=5000+i*1000,
        rebuyLimit=2,lateRegistrationLevel=2,buyInCloseBreakId="br",stages=stages),
        prizeConfiguration=dict(guaranteedPoints=100*i,entriesThreshold=5,additionalPointsPerEntry=10,
                                positions=[dict(place=1,percentage=70),dict(place=2,percentage=30)]))), templates)
    if i == 1 and not list(listed("tournaments")):
        api("/tournaments", "POST", {"templateId": template["id"]})

if not list(listed("shifts")):
    shift_templates = api("/shift-templates")
    api("/shifts/open", "POST", {"templateId": shift_templates[0]["id"], "openingCash": 500000})
print("Demo catalog, stock, tables, templates and open shift ready", flush=True)

users = index("users", "username")
session = next((row for row in listed("tournaments")
                if row["name"] == names[0] and row["status"] == "CREATED"), None)
if session:
    path = f"/tournaments/{session['id']}"
    registered = {row["playerId"] for row in api(path)["participants"]}
    for n in range(1, 10):
        player = users[f"player{n:03}"]["id"]
        if player not in registered:
            api(path+"/participants", "POST", dict(playerId=player, entryType="BUY_IN", checkInNow=n <= 6))
requests = {row["reason"]: row for row in listed("point-requests")}
if "Demo bonus 080" not in requests:
    login("cashier01", "Cashier@123-Demo")
    for n in range(1, 81):
        reason = f"Demo bonus {n:03}"
        if reason not in requests:
            result = api("/point-requests", "POST", dict(kind="MANUAL_BONUS", playerId=users[f"player{n:03}"]["id"],
                         amount=10+(n*n)%1800, reason=reason))
            requests[reason] = result["request"]
    login("admin", "Admin@123-Demo")
for n in range(1, 76):
    row = requests[f"Demo bonus {n:03}"]
    if row["status"] == "PENDING":
        action = "reject" if n % 15 == 0 else "approve"
        api(f"/point-requests/{row['id']}/{action}", "POST", {"reviewNotes": "Demo review"})
print("Demo point requests ready", flush=True)

shift = api("/shifts/current")
if shift:
    products = index("products", "code")
    present = {row["notes"]: row for row in listed("orders")
               if row.get("shiftId") == shift["id"] or
               (row["status"] == "DRAFT" and row.get("shiftId") is None)}
    for notes in ["Demo draft", "Demo pending transfer", "Demo stock sale"]:
        if notes in present:
            order = api("/orders/" + present[notes]["id"])["order"]
        else:
            product = products["D-COFFEE-1"]
            order = api("/orders", "POST", dict(notes=notes, items=[dict(productId=product["id"], quantity=1)]))["order"]
        if order["status"] == "DRAFT" and notes != "Demo draft":
            body = {"method": "BANK_TRANSFER"} if notes == "Demo pending transfer" else {
                "method": "CASH", "amountReceived": 50000}
            api(f"/orders/{order['id']}/checkout", "POST", body,
                uuid.uuid5(uuid.NAMESPACE_URL, f"pjpoker-demo/{shift['id']}/{notes}"))
