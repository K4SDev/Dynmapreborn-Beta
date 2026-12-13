package com.nijiko.permissions;
// Compile-only stub of the Nijikokun Permissions plugin. Not packaged into the plugin jar;
// the real Permissions plugin is used at runtime if installed.
public abstract class PermissionHandler {
    public abstract boolean has(org.bukkit.entity.Player p, String node);
}
