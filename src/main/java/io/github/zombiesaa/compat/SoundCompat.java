package io.github.zombiesaa.compat;

import io.papermc.paper.datacomponent.item.BlocksAttacks;
import io.papermc.paper.datacomponent.item.Consumable;
import net.kyori.adventure.key.Key;
import org.bukkit.Sound;
import org.bukkit.inventory.meta.components.EquippableComponent;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Version bridge for the data-component sound fields.
 *
 * <p>On Paper 26.1.x–26.3 the item data components take Adventure
 * {@link Key}s for sound events, and {@code Sound.INTENTIONALLY_EMPTY} is the
 * registered silence placeholder. 26.4 replaced those fields with
 * {@link Sound} values and removed the placeholder. The API family is chosen
 * at runtime from the parameter type of {@code BlocksAttacks.Builder#blockSound};
 * every version-specific call goes through a cached {@link Method} so this
 * class's constant pool never links against a method or field that only exists
 * on one side.</p>
 *
 * <p>On 26.4+ silence is an inlined sound event at
 * {@link #INLINE_SILENT_KEY} with a fixed range of {@code 0.0}. It has no
 * sound file and no listener inside range, so it stays silent while the
 * item/data component remains a normal, valid one.</p>
 */
public final class SoundCompat {
    /** Location of the inlined silent sound used from 26.4 on (not a registered event). */
    public static final Key INLINE_SILENT_KEY = Key.key("zombiesaa", "silent");

    private static final Key SHIELD_BLOCK = Key.key("minecraft", "item.shield.block");
    private static final Key SHIELD_BREAK = Key.key("minecraft", "item.shield.break");
    private static final Key EMPTY_SOUND = Key.key("minecraft", "intentionally_empty");

    private static final Method BLOCK_SOUND = lookupSoundSetter(BlocksAttacks.Builder.class, "blockSound");
    private static final Method DISABLE_SOUND = lookupSoundSetter(BlocksAttacks.Builder.class, "disableSound");
    private static final Method CONSUME_SOUND = lookupSoundSetter(Consumable.Builder.class, "sound");
    private static final boolean LEGACY_KEY_API = BLOCK_SOUND.getParameterTypes()[0] == Key.class;
    private static final Sound SILENT = createSilentSound();

    private SoundCompat() {
    }

    private static Method lookupSoundSetter(final Class<?> owner, final String name) {
        try {
            return owner.getMethod(name, Key.class);
        } catch (final NoSuchMethodException legacyMissing) {
            try {
                return owner.getMethod(name, Sound.class);
            } catch (final NoSuchMethodException modernMissing) {
                throw new ExceptionInInitializerError(modernMissing);
            }
        }
    }

    private static Sound createSilentSound() {
        try {
            if (LEGACY_KEY_API) {
                return (Sound) Sound.class.getField("INTENTIONALLY_EMPTY").get(null);
            }
            final Method create = Sound.class.getMethod("create", Key.class, Float.class);
            return (Sound) create.invoke(null, INLINE_SILENT_KEY, 0.0f);
        } catch (final ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private static void invoke(final Object builder, final Method setter, final Object keyOrSound) {
        try {
            setter.invoke(builder, keyOrSound);
        } catch (final IllegalAccessException | InvocationTargetException ex) {
            throw new IllegalStateException("sound component call failed: " + setter, ex);
        }
    }

    /** Shield block / axe-disable sounds for the Knife {@code blocks_attacks} component. */
    public static void applyShieldSounds(final BlocksAttacks.Builder builder) {
        if (LEGACY_KEY_API) {
            invoke(builder, BLOCK_SOUND, SHIELD_BLOCK);
            invoke(builder, DISABLE_SOUND, SHIELD_BREAK);
        } else {
            invoke(builder, BLOCK_SOUND, Sound.ITEM_SHIELD_BLOCK);
            invoke(builder, DISABLE_SOUND, Sound.ITEM_SHIELD_BREAK);
        }
    }

    /** Silent consume/use sound for the hold-to-fire consumable component. */
    public static void applySilentConsumeSound(final Consumable.Builder builder) {
        invoke(builder, CONSUME_SOUND, LEGACY_KEY_API ? EMPTY_SOUND : SILENT);
    }

    /** Sets the silent equip sound on an equippable component (slot/model stay untouched). */
    public static void muteEquipSound(final EquippableComponent equippable) {
        equippable.setEquipSound(SILENT);
    }

    /** The Sound object that represents a silent equip/consume sound on this server. */
    public static Sound silentSound() {
        return SILENT;
    }

    /** True when the server uses the pre-26.4 Adventure-Key sound fields. */
    public static boolean usesKeySoundFields() {
        return LEGACY_KEY_API;
    }
}
