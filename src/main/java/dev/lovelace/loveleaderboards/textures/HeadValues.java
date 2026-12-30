package dev.lovelace.loveleaderboards.textures;

import org.bukkit.configuration.Configuration;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Spots a head value that can only draw a default Steve head: a damaged base64 string or a texture
 * hash the skin server cannot hold. A server keeps its old heads.yml, so fixing the bundled file is not enough.
 */
public final class HeadValues {
    private static final Pattern TEXTURE = Pattern.compile(
            "\"url\"\\s*:\\s*\"https?://textures\\.minecraft\\.net/texture/[0-9a-f]{40,64}\"\\s*[,}]");

    private HeadValues() {
    }

    /**
     * Replaces broken head strings of a loaded config, in memory, with the bundled value of the same key
     * (empty when the jar has none, so the caller's own fallback applies).
     */
    public static void repair(Configuration live, Configuration bundled) {
        for (String key : live.getKeys(true)) {
            if (live.get(key) instanceof String value && broken(value)) {
                String shipped = bundled == null ? null : bundled.getString(key);
                live.set(key, shipped == null || broken(shipped) ? "" : shipped);
            }
        }
    }

    /** Only base64 skin values are judged; other formats (URL, hash, material name) pass through. */
    public static boolean broken(String value) {
        if (value == null || !value.trim().startsWith("eyJ")) {
            return false;
        }
        try {
            byte[] json = Base64.getDecoder().decode(value.trim());
            return !TEXTURE.matcher(new String(json, StandardCharsets.UTF_8)).find();
        } catch (IllegalArgumentException exception) {
            return true;
        }
    }
}
