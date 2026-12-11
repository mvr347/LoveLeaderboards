package dev.lovelace.loveleaderboards.textures;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Offline sanity of shipped head values; whether a hash exists on the texture server is checked by hand with curl. */
class ShippedHeadsTest {
    private static final Pattern URL = Pattern.compile("textures\\.minecraft\\.net/texture/([0-9a-f]{60,64})");

    @Test
    void everyShippedValueDecodesToAFullTextureHash() {
        YamlConfiguration heads = YamlConfiguration.loadConfiguration(new InputStreamReader(
                getClass().getResourceAsStream("/heads.yml"), StandardCharsets.UTF_8));
        int checked = 0;
        for (String key : heads.getKeys(true)) {
            String value = heads.getString(key);
            if (value == null || heads.isConfigurationSection(key)) continue;
            String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
            Matcher m = URL.matcher(json);
            assertTrue(m.find(), key + " is not a hex texture url (Mojang hashes are 60-64 chars): " + json);
            checked++;
        }
        assertTrue(checked > 10, "heads.yml looked empty");
    }
}
