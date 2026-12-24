package io.github.zombiesaa.runtime;

import io.github.zombiesaa.runtime.RuntimeSelfTestBridge;
import io.github.zombiesaa.map.MapDefinition;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.logging.Level;

/**
 * P5 (R5-05): player-free runtime self-test entry, moved out of the facade.
 *
 * <p>The service holds only the live facade reference and reads through its
 * existing public accessors; it creates no state and does not touch gameplay
 * while a session is active.</p>
 */
public final class RuntimeDiagnosticsService {

    private final GameManager host;

    public RuntimeDiagnosticsService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    /**
     * Player-free runtime self-test (admin command). Only allowed while no
     * session is active so its temporary block/entity checks cannot collide
     * with live gameplay.
     */
    public boolean runRuntimeSelfTest(final CommandSender sender) {
        if (host.session() != null) {
            GameManager.reply(sender, NamedTextColor.RED,
                    "Stop the active game before running /zombies selftest.",
                    "请先停止当前对局，再运行 /zombies selftest。");
            return false;
        }
        final MapDefinition definition = host.maps().get("aa");
        if (definition == null) {
            GameManager.reply(sender, NamedTextColor.RED,
                    "AA map config is not loaded.", "AA 地图配置未加载。");
            return false;
        }
        final World world = Bukkit.getWorld(definition.world());
        if (world == null) {
            GameManager.replyf(sender, NamedTextColor.RED,
                    "AA world is not loaded: {0}", "AA 世界未加载：{0}", definition.world());
            return false;
        }
        final List<String> lines;
        try {
            lines = RuntimeSelfTestBridge.run(definition, world, host.weaponItems(), host.zombieKey());
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING, "Runtime self-test aborted unexpectedly", ex);
            host.send(sender, "RUNTIME_SELFTEST_ABORTED " + ex, NamedTextColor.RED);
            return false;
        }
        boolean allPass = true;
        for (final String line : lines) {
            host.plugin().getLogger().info(line);
            host.send(sender, line, line.contains("=FAIL") ? NamedTextColor.RED : NamedTextColor.GRAY);
            if (line.contains("=FAIL") || line.contains("FAIL=") && !line.endsWith("FAIL=0")) {
                allPass = false;
            }
        }
        return allPass;
    }
}
