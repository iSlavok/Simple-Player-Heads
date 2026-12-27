package online.slavok.heads.events

import com.mojang.authlib.GameProfile
import online.slavok.heads.ModBehavior
import online.slavok.heads.SimplePlayerHeads
import online.slavok.heads.config.Config
//? if <1.22 {
import net.minecraft.entity.damage.DamageSource
import net.minecraft.item.ItemStack
import net.minecraft.item.Items
//?} else {
/*import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items*/
//?}
//? if <1.20.5 {
/*import net.minecraft.nbt.NbtCompound
import net.minecraft.nbt.NbtHelper
*///?} elif <1.22 {
import net.minecraft.component.DataComponentTypes
import net.minecraft.component.type.ProfileComponent
//?} else {
/*import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.component.ResolvableProfile
*///?}
// Looting enchantment access: a static object <1.21, a data-driven registry entry 1.21+.
//? if <1.21 {
/*import net.minecraft.enchantment.EnchantmentHelper
import net.minecraft.enchantment.Enchantments
*///?} elif <1.22 {
import net.minecraft.enchantment.Enchantments
//?} else {
/*import net.minecraft.world.item.enchantment.Enchantments*/
//?}
//? if <1.22 {
import net.minecraft.entity.ItemEntity
//?} else {
/*import net.minecraft.world.entity.item.ItemEntity*/
//?}

// Player classes were renamed in the unobfuscated (26+) mappings.
//? if <1.22 {
private typealias PlayerType = net.minecraft.entity.player.PlayerEntity
//?} else {
/*private typealias PlayerType = net.minecraft.world.entity.player.Player*/
//?}

object PlayerDeathEvent {
    @JvmStatic
    fun onPlayerDeath(victim: PlayerType, damageSource: DamageSource) {
        if (!ModBehavior.active) return
        val gameProfile = victim.gameProfile
        //? if >=1.22 {
        /*val attacker = damageSource.entity*/
        //?} else {
        val attacker = damageSource.attacker
        //?}
        val killerIsPlayer = attacker is PlayerType
        val killerIsSelf = attacker is PlayerType && attacker.gameProfile == gameProfile
        val lootingLevel = if (attacker is PlayerType) lootingLevelOf(attacker) else 0
        val chance = dropChance(
            SimplePlayerHeads.configManager.config, killerIsPlayer, killerIsSelf, lootingLevel,
        )
        if (rolls(chance, attacker)) addHead(victim)
    }

    /** Looting level of the killer's main-hand weapon (mappings rename the accessor at 1.22). */
    private fun lootingLevelOf(attacker: PlayerType): Int {
        //? if <1.22 {
        return lootingLevel(attacker.mainHandStack)
        //?} else {
        /*return lootingLevel(attacker.mainHandItem)*/
        //?}
    }

    /**
     * Whether the head drops for [chance]. A fractional chance only arises on the player-kill path
     * (looting enabled), where [attacker] is a player and supplies the RNG; 1.0/0.0 short-circuit.
     */
    private fun rolls(chance: Double, attacker: Any?): Boolean = when {
        chance <= 0.0 -> false
        chance >= 1.0 -> true
        attacker is PlayerType -> attacker.random.nextDouble() < chance
        else -> false
    }

    /**
     * Pure decision mirrored from the plugin's HeadDropDecision: the head's drop probability
     * [0.0, 1.0] given how the victim died and the killer's Looting level. `killerIsSelf` and
     * `lootingLevel` are only meaningful when `killerIsPlayer`. Public so gametests can assert it.
     */
    @JvmStatic
    fun dropChance(
        config: Config,
        killerIsPlayer: Boolean,
        killerIsSelf: Boolean,
        lootingLevel: Int,
    ): Double = when {
        killerIsPlayer && killerIsSelf -> if (config.selfKill) 1.0 else 0.0
        killerIsPlayer -> playerKillChance(config, lootingLevel)
        else -> if (config.otherDeaths) 1.0 else 0.0
    }

    private fun playerKillChance(config: Config, lootingLevel: Int): Double {
        if (!config.playerKill) return 0.0
        val looting = config.playerKillLooting
        if (!looting.enabled) return 1.0
        return when (lootingLevel.coerceIn(0, 3)) {
            0 -> looting.noLooting
            1 -> looting.looting1
            2 -> looting.looting2
            else -> looting.looting3
        }
    }

    /**
     * Looting level of [weapon]; 0 if unenchanted. From 1.21 the level is read off the item's own
     * enchantment list: looking the entry up in the world registry needs a different method on
     * 1.21-1.21.1 than on later versions.
     */
    @JvmStatic
    fun lootingLevel(weapon: ItemStack): Int {
        //? if <1.21 {
        /*return EnchantmentHelper.getLevel(Enchantments.LOOTING, weapon)
        *///?} elif <1.22 {
        return weapon.enchantments.enchantmentEntries
            .firstOrNull { it.key.matchesKey(Enchantments.LOOTING) }?.intValue ?: 0
        //?} else {
        /*return weapon.enchantments.entrySet()
            .firstOrNull { it.key.`is`(Enchantments.LOOTING) }?.intValue ?: 0
        *///?}
    }

    /**
     * Gives the victim their head. It joins the inventory, so it drops with the rest of the items
     * (or stays with keepInventory); a full inventory would swallow it, so then it goes on the
     * ground. Room is checked first: in creative mode inserting into a full inventory reports
     * success and discards the item.
     */
    private fun addHead(victim: PlayerType) {
        val head = createHead(victim.gameProfile)
        //? if <1.22 {
        val inventory = victim.inventory
        val fits = inventory.emptySlot >= 0 || inventory.getOccupiedSlotWithRoomForStack(head) >= 0
        if (fits && inventory.insertStack(head)) return
        //? if <1.21.9 {
        val world = victim.world
        //?} else {
        /*val world = victim.entityWorld*/
        //?}
        val item = ItemEntity(world, victim.x, victim.y, victim.z, head)
        item.setToDefaultPickupDelay()
        world.spawnEntity(item)
        //?} else {
        /*val inventory = victim.inventory
        val fits = inventory.freeSlot >= 0 || inventory.getSlotWithRemainingSpace(head) >= 0
        if (fits && inventory.add(head)) return
        val item = ItemEntity(victim.level(), victim.x, victim.y, victim.z, head)
        item.setDefaultPickUpDelay()
        victim.level().addFreshEntity(item)
        *///?}
    }

    /** Builds a player head carrying [gameProfile]. Public so gametests can verify it per version. */
    @JvmStatic
    fun createHead(gameProfile: GameProfile): ItemStack {
        val head = ItemStack(Items.PLAYER_HEAD)
        //? if <1.20.5 {
        /*val skullOwner = NbtHelper.writeGameProfile(NbtCompound(), gameProfile)
        head.orCreateNbt.put("SkullOwner", skullOwner)
        *///?} elif <1.21.9 {
        head.set(DataComponentTypes.PROFILE, ProfileComponent(gameProfile))
        //?} elif <1.22 {
        /*head.set(DataComponentTypes.PROFILE, ProfileComponent.ofStatic(gameProfile))
        *///?} else {
        /*head.set(DataComponents.PROFILE, ResolvableProfile.createResolved(gameProfile))
        *///?}
        return head
    }
}
