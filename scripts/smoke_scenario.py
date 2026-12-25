"""Real deaths between two real players; run by smoke_server.py on every version.

The mod (Fabric) and the plugin (Paper) are meant to behave the same, so both run this.

The server reads one config per run. The default profile covers one side of every option;
SPH_SMOKE_PROFILE=strict covers the other side.
"""
import os
import struct
import time
import uuid

PROFILES = {
    # Only a Looting III kill is certain (100%), one without Looting never drops (0%).
    "default": dict(selfKill=False, playerKill=True, otherDeaths=True, looting=True),
    "strict": dict(selfKill=True, playerKill=True, otherDeaths=False, looting=False),
}
PROFILE = PROFILES[os.environ.get("SPH_SMOKE_PROFILE", "default")]

HERE = (0.5, -60.0, 2.5)  # where the victim stands; the killer stands two blocks south


def prepare(folder, platform, version):
    flag = {True: "true", False: "false"}
    values = {name: flag[value] for name, value in PROFILE.items()}
    # noLooting is left out on purpose: its default is 0.0, and the mod must add it to the file.
    chances = (("looting1", 0.0), ("looting2", 0.0), ("looting3", 1.0))
    if platform == "fabric":
        path = folder / "config" / "simple-player-heads.toml"
        text = (f"selfKill = {values['selfKill']}\nplayerKill = {values['playerKill']}\n"
                f"otherDeaths = {values['otherDeaths']}\n\n[playerKillLooting]\n"
                f"enabled = {values['looting']}\n"
                + "".join(f"{name} = {chance}\n" for name, chance in chances))
    else:
        path = folder / "plugins" / "SimplePlayerHeads" / "config.yml"
        text = (f"selfKill: {values['selfKill']}\nplayerKill: {values['playerKill']}\n"
                f"otherDeaths: {values['otherDeaths']}\nplayerKillLooting:\n"
                f"  enabled: {values['looting']}\n"
                + "".join(f"  {name}: {chance}\n" for name, chance in chances))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)


def track_player(bot, player_uuid):
    """Learn a player's entity id from its spawn packet.

    Bot.track() is not enough for players: the player list packet carries the same uuid.
    Only the spawn packet has the uuid followed by a position, and the height is known here.
    """
    wanted, height = uuid.UUID(player_uuid).bytes, struct.pack(">d", HERE[1])
    original = bot.handle

    def handle(number, data):
        original(number, data)
        at = data.find(wanted)
        if bot.phase == "play" and 0 < at <= 5 and 0 <= data.find(height, at + 16) - at - 24 <= 2:
            value = shift = 0
            for byte in data[:at]:
                value |= (byte & 0x7F) << shift
                shift += 7
            bot.entity_ids[player_uuid] = value

    bot.handle = handle


def scenario(ctx):
    components = ctx.key >= (1, 20, 5)
    keep_rule = "keep_inventory" if ctx.key >= (1, 21, 11) else "keepInventory"
    victim_uuid = ctx.player_uuid("Victim")
    ints = ",".join(map(str, struct.unpack(">4i", uuid.UUID(victim_uuid).bytes)))
    head = 'id:"minecraft:player_head"'
    owned = head + (f',components:{{"minecraft:profile":{{name:"Victim",id:[I;{ints}]}}}}' if components
                    else f',tag:{{SkullOwner:{{Name:"Victim",Id:[I;{ints}]}}}}')

    config = ctx.folder / ("config/simple-player-heads.toml" if ctx.platform == "fabric"
                           else "plugins/SimplePlayerHeads/config.yml")
    if ctx.platform == "fabric":
        text = config.read_text()
        ctx.check("noLooting = 0.0" in text, "a config without an option gains it")
        ctx.check("looting3 = 1.0" in text and "looting1 = 0.0" in text, "a config keeps its values")

    killer = ctx.join("Killer")
    victim = ctx.join("Victim")
    track_player(killer, victim_uuid)
    # The flat world spawns slimes, which kill the players and spoil the case under test.
    ctx.command("difficulty peaceful")
    ctx.command(f"gamerule {keep_rule} false")
    ctx.command("effect give Killer minecraft:strength 3600 60")

    def on_ground(item):
        return ctx.test(f"entity @e[type=item,nbt={{Item:{{{item}}}}}]")

    def carried(who, item):
        return ctx.test(f"entity @a[name={who},nbt={{Inventory:[{{{item}}}]}}]")

    def dead():
        return ctx.test("entity @a[name=Victim,nbt={Health:0.0f}]")

    def arrange(inventory_full=False, keep=False):
        ctx.command(f"gamerule {keep_rule} {'true' if keep else 'false'}")
        ctx.command("kill @e[type=item]")
        ctx.command("kill @e[type=arrow]")
        ctx.command("clear Victim")
        ctx.command("clear Killer")
        if inventory_full:
            ctx.command("give Victim minecraft:stone 2304")
            ctx.check(carried("Victim", "Slot:0b") and carried("Victim", "Slot:35b"),
                      "the inventory was filled")
        ctx.command("tp Killer 0.5 -60 0.5 0 0")
        ctx.command("tp Victim %s %s %s" % HERE)
        rejoin()
        ctx.ticks(60)  # a player who just joined cannot be hurt for 60 ticks

    def rejoin():
        """The one way to make every version send the killer a new spawn packet of the victim."""
        nonlocal victim
        victim.leave()
        ctx.eventually(lambda: not ctx.test("entity @a[name=Victim]"), "the victim left")
        killer.entity_ids.pop(victim_uuid, None)
        victim = ctx.join("Victim")
        killer.entity(victim_uuid)

    def slay(looting):
        ctx.command("item replace entity Killer weapon.mainhand with minecraft:diamond_sword")
        if looting:
            ctx.command("enchant Killer minecraft:looting 3")
        killer.attack(victim_uuid)

    def shoot_self():
        x, y, z = HERE
        # High up: an arrow can hit its owner only once it has been clear of them, and
        # 1.21.2-1.21.8 look for that after the first move instead of before it.
        ctx.command(f"summon minecraft:arrow {x} {y + 9} {z} "
                    f"{{Owner:[I;{ints}],Motion:[0.0,-1.5,0.0],damage:100.0d}}")

    def die(how, what):
        how()
        if not ctx.eventually(dead, f"{what}: the victim died"):
            return
        ctx.command("tp Killer 0.5 -60 -30.5")  # before the drops can be picked up
        ctx.ticks(5)

    def respawn():
        if not dead():
            return
        victim.respawn()
        deadline = time.time() + 10
        while dead() and time.time() < deadline:
            time.sleep(0.1)
        if "loaded" in victim.ids["play", "out"]:
            victim.out("loaded")

    def expect(wanted, what):
        if wanted:
            ctx.check(on_ground(owned), f"{what}: the victim's head lies on the ground")
        else:
            ctx.check(not on_ground(head), f"{what}: no head on the ground")
            ctx.check(not carried("Victim", head) and not carried("Killer", head),
                      f"{what}: no head in an inventory")

    looting = PROFILE["looting"]
    cases = [
        ("killed without Looting", PROFILE["playerKill"] and not looting, lambda: slay(False)),
        ("killed with Looting III", PROFILE["playerKill"], lambda: slay(True)),
        ("death without a killer", PROFILE["otherDeaths"], lambda: ctx.command("kill Victim")),
        ("killed by the own arrow", PROFILE["selfKill"], shoot_self),
    ]
    for what, wanted, how in cases:
        arrange()
        die(how, what)
        expect(wanted, what)
        respawn()

    what = "full inventory"
    arrange(inventory_full=True)
    die(lambda: slay(True), what)
    expect(True, what)
    respawn()

    what = "keepInventory"
    arrange(keep=True)
    die(lambda: slay(True), what)
    ctx.check(carried("Victim", owned), f"{what}: the head is in the inventory")
    ctx.check(not on_ground(head), f"{what}: no head on the ground")
    respawn()

    what = "keepInventory with a full inventory"
    arrange(inventory_full=True, keep=True)
    die(lambda: slay(True), what)
    expect(True, what)
    respawn()

    ctx.check(killer.kicked is None, f"the killer stayed online ({killer.kicked})")
    ctx.check(victim.kicked is None, f"the victim stayed online ({victim.kicked})")
