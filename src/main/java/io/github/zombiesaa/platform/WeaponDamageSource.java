package io.github.zombiesaa.platform;

import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.tag.TagKey;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;

/**
 * 2026-12-21 19:4x: the custom damage type used for every plugin-delivered
 * weapon / skill hit on a session zombie.
 *
 * <p>User feedback: the original Hypixel Zombies has no hurt-invulnerability
 * gap between hits ("原版 hypixel zombies 没有伤害间隙"), and the Zapper's
 * round-robin bounces onto the same zombie with fewer than 4 / 5 targets were
 * losing damage: every bounce of one trigger pull lands in the same tick, so
 * after the first {@code target.damage(...)} vanilla's
 * {@code invulnerableTime > invulnerableDuration / 2} check dropped every
 * later hit whose amount was {@code <= lastHurt} (see
 * {@code net.minecraft.world.entity.LivingEntity.hurtServer}, which skips that
 * drop only when the damage source {@code is(DamageTypeTags.BYPASSES_COOLDOWN)}).</p>
 *
 * <p>The bundled data pack
 * {@code datapacks/zombiesaa_weapon_damage} (inside the plugin jar, deployed to
 * the world's {@code datapacks/} folder) registers the damage type
 * {@code zombiesaa:weapon} and lists it in
 * {@code data/minecraft/tags/damage_type/bypasses_cooldown.json}. Hits built
 * through {@link #create(Entity)} therefore bypass the hurt cooldown in
 * vanilla, exactly like a damage type in the {@code #minecraft:bypasses_cooldown}
 * tag. The type carries no {@code bypasses_armor} tag, so the plugin's own
 * flat-1.8 armour rule still applies through {@code EntityDamageEvent}.</p>
 *
 * <p>{@code message_id} is {@code "player"} (same "X was slain by Y using
 * [weapon]" death message as a player attack); {@code exhaustion} 0.0;
 * {@code scaling} {@code when_caused_by_living_non_player} (no difficulty
 * scaling for player-caused damage).</p>
 *
 * <p>Pure Bukkit API lookup — returns {@code null} / falls back cleanly when
 * the data pack is not loaded, so a missing pack can never crash a shot.</p>
 */
public final class WeaponDamageSource {
    /** Namespace of the bundled custom damage type. */
    public static final String NAMESPACE = "zombiesaa";
    /** Path of the bundled custom damage type: {@code zombiesaa:weapon}. */
    public static final String PATH = "weapon";
    /** Key of the custom damage type. */
    public static final NamespacedKey KEY = new NamespacedKey(NAMESPACE, PATH);
    /** Vanilla tag that makes a damage source skip the hurt invulnerability window. */
    public static final String BYPASSES_COOLDOWN_TAG = "minecraft:bypasses_cooldown";

    private WeaponDamageSource() {
    }

    /** The custom {@code zombiesaa:weapon} damage type, or {@code null} when the data pack is not loaded. */
    public static DamageType damageType() {
        return Registry.DAMAGE_TYPE.get(KEY);
    }

    /** True when the bundled data pack registered {@code zombiesaa:weapon}. */
    public static boolean isRegistered() {
        return damageType() != null;
    }

    /** True when {@code type} is listed in {@code #minecraft:bypasses_cooldown}. */
    public static boolean bypassesCooldown(final DamageType type) {
        if (type == null) {
            return false;
        }
        final Registry<DamageType> registry = Registry.DAMAGE_TYPE;
        final TagKey<DamageType> tag = TagKey.create(RegistryKey.DAMAGE_TYPE, BYPASSES_COOLDOWN_TAG);
        if (!registry.hasTag(tag)) {
            return false;
        }
        return registry.getTag(tag).resolve(registry).contains(type);
    }

    /**
     * Builds a player-attributed {@code zombiesaa:weapon} damage source for
     * {@code attacker}, or {@code null} when the custom damage type is not
     * registered (data pack missing). {@code attacker} may be {@code null} for
     * an unattributed probe.
     */
    public static DamageSource create(final Entity attacker) {
        final DamageType type = damageType();
        if (type == null) {
            return null;
        }
        final DamageSource.Builder builder = DamageSource.builder(type);
        if (attacker != null) {
            builder.withCausingEntity(attacker).withDirectEntity(attacker);
        }
        return builder.build();
    }
}
