"""Writes the AI demo's village (F-038, I-1070): three maps and eight villagers' routines.

Run from the repository root: python assets-src/demo-ai/make_village.py

Maps (demos/demo-ai/core/assets/maps): town.tmx, farm.tmx, mill.tmx, 30 x 17 tiles of the dungeon tileset. Buildings
are wall outlines with a door gap; each map has a door to the others ("<map>/door", a gap in its border). Places are
objects of class "place" on the "places" layer (spawn = false), named "<map>/<name>".

Routines (demos/demo-ai/core/assets/ai/<villager>.routine.json), each with four routines in priority order: the
spring fair (a special day of the calendar), rain or storm, the Saturday market, and the default day: wake, breakfast,
work, lunch, work, an evening visit, dinner, sleep. The headless VillageScenarioTest reads the same files.
"""
import json
import os
import random

ASSETS = os.path.join("demos", "demo-ai", "core", "assets")
W, H, T = 30, 17, 16
FLOOR = [13, 13, 13, 12, 21, 22, 30, 31]
WALL = [43, 44, 52, 54]
DOOR_ROWS = (7, 8, 9)


class Map:
    def __init__(self, name, door_side):
        self.name = name
        self.solid = [[False] * W for _ in range(H)]
        self.places = []   # (id, col, row, radius)
        for x in range(W):
            self.solid[0][x] = self.solid[H - 1][x] = True
        for y in range(H):
            self.solid[y][0] = self.solid[y][W - 1] = True
        door_col = W - 1 if door_side == "right" else 0
        for y in DOOR_ROWS:
            self.solid[y][door_col] = False
        self.place("door", door_col, 8)

    def building(self, name, x, y, w, h, door="bottom"):
        """A wall outline with its door gap; returns the interior's top-left corner."""
        for i in range(x, x + w):
            self.solid[y][i] = self.solid[y + h - 1][i] = True
        for j in range(y, y + h):
            self.solid[j][x] = self.solid[j][x + w - 1] = True
        mid = x + w // 2
        self.solid[y + h - 1 if door == "bottom" else y][mid] = False
        return x + 1, y + 1

    def block(self, x, y, w, h):
        for j in range(y, y + h):
            for i in range(x, x + w):
                self.solid[j][i] = True

    def place(self, name, col, row, radius=0):
        assert not self.solid[row][col] or name == "door", (self.name, name)
        self.places.append((self.name + "/" + name, col, row, radius))

    def write(self):
        random.seed(sum(ord(c) for c in self.name))
        floor = [[random.choice(FLOOR) for _ in range(W)] for _ in range(H)]
        walls = [[random.choice(WALL) if self.solid[y][x] else 0 for x in range(W)] for y in range(H)]
        for (pid, col, row, radius) in self.places:
            assert not self.solid[row][col], pid

        def csv(rows):
            return ",\n".join(",".join(str(v) for v in r) for r in rows)

        out = ['<?xml version="1.0" encoding="UTF-8"?>',
               '<map version="1.10" tiledversion="1.11.0" orientation="orthogonal" renderorder="right-down" '
               'width="%d" height="%d" tilewidth="%d" tileheight="%d" infinite="0" nextlayerid="4" '
               'nextobjectid="%d">' % (W, H, T, T, len(self.places) + 1),
               ' <properties>', '  <property name="title" value="%s"/>' % self.name.capitalize(), ' </properties>',
               ' <tileset firstgid="1" source="dungeon.tsx"/>',
               ' <layer id="1" name="floor" width="%d" height="%d">' % (W, H),
               '  <properties><property name="renderLayer" value="floor"/></properties>',
               '  <data encoding="csv">', csv(floor), '</data>', ' </layer>',
               ' <layer id="2" name="walls" width="%d" height="%d">' % (W, H),
               '  <properties><property name="renderLayer" value="floor"/></properties>',
               '  <data encoding="csv">', csv(walls), '</data>', ' </layer>',
               ' <objectgroup id="3" name="places">',
               '  <properties><property name="spawn" type="bool" value="false"/></properties>']
        for i, (pid, col, row, radius) in enumerate(self.places):
            props = ('<properties><property name="radius" type="float" value="%g"/></properties>' % radius
                     if radius else "")
            out.append('  <object id="%d" name="%s" type="place" x="%d" y="%d">%s<point/></object>'
                       % (i + 1, pid, col * T + T // 2, row * T + T // 2, props))
        out += [' </objectgroup>', '</map>']
        with open(os.path.join(ASSETS, "maps", self.name + ".tmx"), "w", newline="\n") as f:
            f.write("\n".join(out) + "\n")


def maps():
    town = Map("town", "right")
    x, y = town.building("robin_house", 2, 1, 6, 5)
    town.place("robin_bed", x, y)
    town.place("eve_bed", x + 3, y)
    town.place("robin_table", x + 1, y + 2)
    x, y = town.building("inn", 10, 1, 9, 5)
    town.place("inn_counter", x + 3, y)
    town.place("cora_bed", x + 6, y)
    for i in range(4):
        town.place("inn_table%d" % (i + 1), x + i * 2, y + 2)
    x, y = town.building("forge", 21, 1, 6, 5)
    town.place("anvil", x + 1, y + 1)
    town.place("dan_bed", x + 3, y)
    town.place("dan_table", x + 3, y + 2)
    x, y = town.building("gus_house", 2, 11, 6, 5, door="top")
    town.place("gus_bed", x, y + 2)
    town.place("gus_table", x + 3, y + 1)
    x, y = town.building("shop", 20, 11, 7, 5, door="top")
    town.place("shop_counter", x + 2, y + 2)
    town.place("square", 14, 9, 3)
    town.place("bench", 11, 11)
    for i in range(3):
        town.place("stall%d" % (i + 1), 12 + i * 3, 7)

    farm = Map("farm", "left")
    x, y = farm.building("farmhouse", 2, 1, 6, 5)
    farm.place("ada_bed", x, y)
    farm.place("ada_table", x + 2, y + 2)
    x, y = farm.building("barn", 19, 1, 8, 6)
    farm.place("barn", x + 3, y + 2)
    farm.place("field", 15, 11, 4)

    mill = Map("mill", "left")
    x, y = mill.building("millhouse", 3, 1, 7, 6)
    mill.place("stones", x + 2, y + 2)
    x, y = mill.building("cottage", 13, 1, 7, 5)
    mill.place("ben_bed", x, y)
    mill.place("finn_bed", x + 4, y)
    mill.place("cottage_table", x + 2, y + 2)
    mill.block(19, 10, 7, 5)   # the pond
    mill.place("pond", 17, 12, 1.5)
    return [town, farm, mill]


# name: home bed, home table, work place, work radius (0: stand, playing "anim"), indoor work for rainy days,
#       lunch, evening visit, market place, speed
VILLAGERS = {
    "robin": ("town/robin_bed", "town/robin_table", "town/shop_counter", 0, None, "town/inn_table1",
              "town/square", "town/stall1"),
    "eve": ("town/eve_bed", "town/robin_table", "town/square", 3, "town/inn_table4", "town/robin_table",
            "town/bench", "town/square"),
    "cora": ("town/cora_bed", "town/inn_counter", "town/inn_counter", 0, None, "town/inn_counter",
             "town/inn_counter", "town/stall2"),
    "dan": ("town/dan_bed", "town/dan_table", "town/anvil", 0, None, "town/inn_table2", "town/bench",
            "town/square"),
    "gus": ("town/gus_bed", "town/gus_table", "town/bench", 0, "town/inn_table3", "town/inn_table3",
            "town/square", "town/square"),
    "ada": ("farm/ada_bed", "farm/ada_table", "farm/field", 4, "farm/barn", "farm/ada_table", "town/inn_table2",
            "town/stall3"),
    "ben": ("mill/ben_bed", "mill/cottage_table", "mill/stones", 0, None, "mill/cottage_table", "town/shop_counter",
            "town/square"),
    "finn": ("mill/finn_bed", "mill/cottage_table", "mill/pond", 2, "mill/cottage_table", "mill/cottage_table",
             "town/inn_table4", "town/square"),
}


def entry(at, do, place, radius=0, anim=None):
    e = {"at": at, "do": do, "place": place}
    if radius:
        e["tree"] = "ai/stroll"
        e["radius"] = radius
    elif anim:
        e["anim"] = anim
    return e


def routines(name):
    bed, table, work, radius, rainy, lunch, visit, market = VILLAGERS[name]
    rain_work = rainy or work
    rain_radius = 0 if rainy else radius
    home = bed.split("/")[0]
    day = [entry("06:00", "wake", bed, anim="stretch"),
           entry("07:00", "breakfast", table, anim="eat"),
           entry("08:00", "work", work, radius, anim="work"),
           entry("12:00", "lunch", lunch, anim="eat"),
           entry("13:00", "work", work, radius, anim="work"),
           entry("18:00", "visit", visit, 2),
           entry("20:00", "dinner", table, anim="eat"),
           entry("22:00", "sleep", bed, anim="sleep")]
    rain = [entry("06:00", "wake", bed, anim="stretch"),
            entry("07:00", "breakfast", table, anim="eat"),
            entry("08:00", "work", rain_work, rain_radius, anim="work"),
            entry("12:00", "lunch", lunch, anim="eat"),
            entry("13:00", "work", rain_work, rain_radius, anim="work"),
            entry("18:00", "dinner", table, anim="eat"),
            entry("21:00", "sleep", bed, anim="sleep")]
    saturday = [entry("06:00", "wake", bed, anim="stretch"),
                entry("07:00", "breakfast", table, anim="eat"),
                entry("09:00", "market", market, 0 if "stall" in market else 3, anim="sell"),
                entry("13:00", "lunch", lunch, anim="eat"),
                entry("14:00", "market", market, 0 if "stall" in market else 3, anim="sell"),
                entry("19:00", "dinner", table, anim="eat"),
                entry("22:00", "sleep", bed, anim="sleep")]
    fair = [entry("06:00", "wake", bed, anim="stretch"),
            entry("08:00", "breakfast", table, anim="eat"),
            entry("10:00", "fair", "town/square", 3),
            entry("19:00", "dinner", "town/inn_counter" if name == "cora" else table, anim="eat"),
            entry("23:00", "sleep", bed, anim="sleep")]
    return {"version": 1, "character": name, "home": home, "speed": 2.5,
            "routines": [{"when": {"festival": "spring_fair"}, "entries": fair},
                         {"when": {"weather": ["rain", "storm"]}, "entries": rain},
                         {"when": {"weekday": "sat"}, "entries": saturday},
                         {"when": "default", "entries": day}],
            "interrupts": [{"when": {"condition": "check", "slot": "talk", "is": True}, "tree": "ai/talk"}]}


def main():
    all_maps = maps()
    for m in all_maps:
        m.write()
    places = {p[0] for m in all_maps for p in m.places}
    for name in VILLAGERS:
        data = routines(name)
        for r in data["routines"]:
            for e in r["entries"]:
                assert e["place"] in places, (name, e["place"])
        with open(os.path.join(ASSETS, "ai", name + ".routine.json"), "w", newline="\n") as f:
            json.dump(data, f, indent=1)
            f.write("\n")
    print("wrote %d maps (%d places) and %d routines" % (len(all_maps), len(places), len(VILLAGERS)))


if __name__ == "__main__":
    main()
