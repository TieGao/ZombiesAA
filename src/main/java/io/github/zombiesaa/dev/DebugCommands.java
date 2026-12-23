package io.github.zombiesaa.dev;

import io.github.zombiesaa.runtime.admin.AdminDebugHost;
import io.github.zombiesaa.runtime.admin.AdminDebugService;
import org.bukkit.command.CommandSender;

/**
 * Legacy compatibility facade for the former {@code DebugCommands} base class.
 *
 * <p><b>Since R4-05 this class is no longer part of the runtime inheritance
 * chain and holds no state.</b> The debug behaviour lives in
 * {@link AdminDebugService} ({@code runtime.admin}), which receives the live
 * runtime through the {@link AdminDebugHost} port. {@code GameManager} extends
 * {@code WeaponCombat} directly and keeps the public {@code debugX} entry
 * points used by {@code ZombiesCommand}.</p>
 *
 * <p>This shim exists only so out-of-tree/admin callers that still construct
 * the old type against an {@code AdminDebugHost} keep compiling; production
 * code does not use it. Every method delegates to a stateless
 * {@link AdminDebugService} bound to the supplied host.</p>
 *
 * @deprecated use {@link AdminDebugService} directly.
 */
@Deprecated
public final class DebugCommands {

    private final AdminDebugService adminDebugService;

    public DebugCommands(final AdminDebugHost host) {
        this.adminDebugService = new AdminDebugService(host);
    }

    public void debugGold(final CommandSender sender, final String playerName, final long amount) {
        adminDebugService.debugGold(sender, playerName, amount);
    }

    public void debugGiveWeapon(final CommandSender sender, final String playerName,
                                final String weaponId, final String slotArg) {
        adminDebugService.debugGiveWeapon(sender, playerName, weaponId, slotArg);
    }

    public void debugUpgradeWeapon(final CommandSender sender, final String playerName) {
        adminDebugService.debugUpgradeWeapon(sender, playerName);
    }

    public void debugGiveSkill(final CommandSender sender, final String playerName, final String skillId) {
        adminDebugService.debugGiveSkill(sender, playerName, skillId);
    }

    public void debugBuyPerk(final CommandSender sender, final String playerName, final String perkId) {
        adminDebugService.debugBuyPerk(sender, playerName, perkId);
    }

    public void debugGrantPerk(final CommandSender sender, final String playerName, final String perkId) {
        adminDebugService.debugGrantPerk(sender, playerName, perkId);
    }

    public void debugRefill(final CommandSender sender, final String playerName) {
        adminDebugService.debugRefill(sender, playerName);
    }

    public void debugKillZombies(final CommandSender sender, final String playerName) {
        adminDebugService.debugKillZombies(sender, playerName);
    }

    public void debugSetRound(final CommandSender sender, final int roundNumber) {
        adminDebugService.debugSetRound(sender, roundNumber);
    }

    public void debugDown(final CommandSender sender, final String playerName) {
        adminDebugService.debugDown(sender, playerName);
    }

    public void debugRevive(final CommandSender sender, final String playerName) {
        adminDebugService.debugRevive(sender, playerName);
    }

    public void debugBreakWindow(final CommandSender sender, final String windowId) {
        adminDebugService.debugBreakWindow(sender, windowId);
    }

    public void debugCubeProbe(final CommandSender sender, final String kindArg) {
        adminDebugService.debugCubeProbe(sender, kindArg);
    }

    public void debugPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        adminDebugService.debugPowerUp(sender, playerName, powerUpId);
    }

    public void debugMachine(final CommandSender sender, final String playerName,
                             final String componentId, final String option) {
        adminDebugService.debugMachine(sender, playerName, componentId, option);
    }

    public void debugDropPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        adminDebugService.debugDropPowerUp(sender, playerName, powerUpId);
    }
}
