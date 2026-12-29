package io.github.zombiesaa.runtime;

import io.github.arcadecore.api.LeaseAcquireResult;
import io.github.arcadecore.api.LeaseState;
import io.github.zombiesaa.api.CompanionActions;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.core.content.ComponentType;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.Optional;

/** Controlled action bridge; every method reuses the normal gameplay service path. */
public final class CompanionActionsImpl implements CompanionActions {
    private final GameManager manager;

    public CompanionActionsImpl(final GameManager manager) {
        this.manager = manager;
    }

    private GamePlayer gp(final Player player) {
        final GameSession session = manager.currentSession();
        if (session == null || player == null) {
            return null;
        }
        return session.getPlayer(player.getUniqueId());
    }

    @Override
    public GameSession session() {
        return manager.currentSession();
    }

    @Override
    public WeaponType weaponOf(final ItemStack item) {
        return item == null ? null : manager.weaponItems().weaponOf(item);
    }

    @Override
    public boolean selectHotbar(final Player player, final int slot) {
        if (player == null || slot < 0 || slot > 8) {
            return false;
        }
        player.getInventory().setHeldItemSlot(slot);
        manager.refreshHud();
        return true;
    }

    @Override
    public boolean fire(final Player player, final String weaponId) {
        final GamePlayer gp = gp(player);
        final WeaponType type = WeaponType.byId(weaponId);
        if (gp == null || type == null || !type.isFirearm()) {
            return false;
        }
        manager.weaponCombat().handleFire(player, gp, type);
        return true;
    }

    @Override
    public boolean reload(final Player player, final String weaponId) {
        final GamePlayer gp = gp(player);
        final WeaponType type = WeaponType.byId(weaponId);
        if (gp == null || type == null || !type.isFirearm()) {
            return false;
        }
        manager.weaponCombat().handleReload(player, gp, type);
        return true;
    }

    @Override
    public boolean useSkill(final Player player, final String skillId) {
        final GamePlayer gp = gp(player);
        final SkillType skill = SkillType.byId(skillId);
        if (gp == null || skill == null) {
            return false;
        }
        manager.weaponSkills().handleSkillUse(player, gp, skill);
        return true;
    }

    @Override
    public boolean attack(final Player player, final LivingEntity target) {
        if (player == null || target == null || target.isDead() || !target.isValid()) {
            return false;
        }
        player.attack(target);
        return true;
    }

    @Override
    public boolean setSneaking(final Player player, final boolean sneaking) {
        if (player == null) {
            return false;
        }
        player.setSneaking(sneaking);
        return true;
    }

    @Override
    public boolean setLook(final Player player, final float yaw, final float pitch) {
        if (player == null) {
            return false;
        }
        player.setRotation(yaw, pitch);
        return true;
    }

    @Override
    public boolean setVelocity(final Player player, final Vector velocity) {
        if (player == null || velocity == null) {
            return false;
        }
        player.setVelocity(velocity);
        return true;
    }

    @Override
    public boolean setGravity(final Player player, final boolean gravity) {
        if (player == null) {
            return false;
        }
        player.setGravity(gravity);
        return true;
    }

    @Override
    public boolean startUsingItem(final Player player, final EquipmentSlot hand) {
        if (player == null || hand == null) {
            return false;
        }
        player.startUsingItem(hand);
        return true;
    }

    @Override
    public boolean clearActiveItem(final Player player) {
        if (player == null) {
            return false;
        }
        player.clearActiveItem();
        return true;
    }

    @Override
    public boolean joinCurrentSession(final Player player) {
        final GameSession session = manager.currentSession();
        if (session == null || player == null || session.getPhase() == GamePhase.GAME_OVER
                || session.getPlayer(player.getUniqueId()) != null) {
            return false;
        }
        final LeaseAcquireResult acquired = manager.arcadeLeases()
                .acquireSolo(player.getUniqueId(), LeaseState.PREPARING);
        if (!acquired.success()) {
            return false;
        }
        final GamePlayer gp = new GamePlayer(player.getUniqueId(), player.getName());
        if (!session.addPlayer(gp)) {
            manager.arcadeLeases().releasePlayer(player.getUniqueId());
            return false;
        }
        if (session.getPhase() == GamePhase.RUNNING && !manager.arcadeLeases().markPlaying()) {
            session.removePlayer(player.getUniqueId());
            manager.arcadeLeases().releasePlayer(player.getUniqueId());
            return false;
        }
        manager.preparePlayer(player, manager.activeSpawn());
        if (session.getPhase() == GamePhase.COUNTDOWN) {
            manager.applyPreGameLoadout(player, gp);
        }
        manager.refreshHud();
        return true;
    }

    @Override
    public boolean removeFromCurrentSession(final Player player) {
        final GameSession session = manager.currentSession();
        if (session == null || player == null || session.getPhase() != GamePhase.COUNTDOWN) {
            return false;
        }
        final boolean removed = session.removePlayer(player.getUniqueId()) != null;
        if (removed) {
            manager.arcadeLeases().releasePlayer(player.getUniqueId());
        }
        return removed;
    }

    @Override
    public boolean interactBlock(final Player player, final Block block) {
        final GamePlayer gp = gp(player);
        if (gp == null || block == null) {
            return false;
        }
        final BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        final Optional<DoorDefinition> door = manager.doorForInteraction(pos);
        if (door.isPresent()) {
            manager.handleDoorClick(player, gp, door.get());
            return true;
        }
        if (manager.activeMap() != null) {
            final Optional<ComponentDefinition> exact = manager.activeMap().componentAt(pos);
            if (exact.isPresent()) {
                manager.m4Runtime().handleComponentClick(player, gp, exact.get());
                return true;
            }
            final Optional<ComponentDefinition> near = manager.activeMap().componentNear(pos);
            if (near.isPresent()) {
                manager.m4Runtime().handleComponentClick(player, gp, near.get());
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean openDoor(final Player player, final String doorId) {
        final GamePlayer gp = gp(player);
        if (gp == null || manager.activeMap() == null || doorId == null) {
            return false;
        }
        for (final DoorDefinition door : manager.activeMap().doors()) {
            if (door.id().equalsIgnoreCase(doorId)) {
                manager.handleDoorClick(player, gp, door);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean useComponent(final Player player, final String componentId) {
        final GamePlayer gp = gp(player);
        if (gp == null || manager.activeMap() == null || componentId == null) {
            return false;
        }
        for (final ComponentDefinition component : manager.activeMap().components()) {
            if (component.id().equalsIgnoreCase(componentId)) {
                manager.m4Runtime().handleComponentClick(player, gp, component);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean useFloatingShop(final Player player, final String componentId) {
        final GamePlayer gp = gp(player);
        if (gp == null || manager.activeMap() == null || componentId == null) {
            return false;
        }
        for (final ComponentDefinition component : manager.activeMap().components()) {
            if (component.id().equalsIgnoreCase(componentId)) {
                manager.m4Runtime().useFloatingShop(player, component);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean buyArmor(final Player player) {
        return useFirstComponent(player, ComponentType.ARMOR_SHOP, null);
    }

    @Override
    public boolean buyWeapon(final Player player, final String weaponId) {
        return useFirstComponent(player, ComponentType.WEAPON_SHOP, weaponId);
    }

    @Override
    public boolean refillAmmo(final Player player) {
        return useFirstComponent(player, ComponentType.AMMO_REFILL, null);
    }

    @Override
    public boolean isPowerUpItem(final org.bukkit.entity.Item item) {
        return manager.m4Runtime().isPowerUpItem(item);
    }

    @Override
    public boolean reviveCompanion(final Player player) {
        final GamePlayer gp = gp(player);
        return gp != null && gp.isDowned()
                && manager.m4Runtime().debugRevive(player, gp);
    }

    @Override
    public int eliminateNearbyZombies(final Player player, final org.bukkit.Location center,
                                      final double radius) {
        return player == null || center == null ? 0
                : manager.killZombiesNear(center, radius, player);
    }

    private boolean useFirstComponent(final Player player, final ComponentType type,
                                      final String weaponId) {
        final GamePlayer gp = gp(player);
        if (gp == null || manager.activeMap() == null) {
            return false;
        }
        for (final ComponentDefinition component : manager.activeMap().components()) {
            if (component.type() != type) {
                continue;
            }
            if (weaponId != null && !weaponId.equalsIgnoreCase(component.weaponId())) {
                continue;
            }
            manager.m4Runtime().handleComponentClick(player, gp, component);
            return true;
        }
        return false;
    }

}
