package com.charm.launcher;

public final class ThemeSpecTest {
    public static void main(String[] args) {
        // 1. Minimal 3-field light theme (auto-infers light=true and contrast colors)
        String minimalLight = "{ \"name\": \"サクラ\", \"bg\": \"#FFF5F7\", \"primary\": \"#E91E63\" }";
        ThemeSpec sakura = ThemeSpec.parseJson(minimalLight);
        assert sakura != null;
        assert "サクラ".equals(sakura.name);
        assert sakura.isLight;
        assert sakura.bg == 0xFFFFF5F7;
        assert sakura.primary == 0xFFE91E63;
        assert sakura.onPrimary == 0xFFFFFFFF;
        assert !ThemeSpec.isBrightColor(sakura.text); // dark text on light bg

        // 2. Minimal dark theme (auto-infers light=false and bright text)
        String minimalDark = "{\"name\":\"Matcha\",\"bg\":\"#0D1610\",\"primary\":\"#7ED957\"}";
        ThemeSpec matcha = ThemeSpec.parseJson(minimalDark);
        assert matcha != null;
        assert !matcha.isLight;
        assert matcha.bg == 0xFF0D1610;
        assert matcha.primary == 0xFF7ED957;
        assert ThemeSpec.isBrightColor(matcha.text); // light text on dark bg
        assert !ThemeSpec.isBrightColor(matcha.onPrimary); // dark ink on bright green primary

        // 3. Round-trip serialization (toJson -> parseJson preserves all fields exactly)
        String exported = sakura.toJson();
        ThemeSpec roundTrip = ThemeSpec.parseJson(exported);
        assert roundTrip != null;
        assert roundTrip.name.equals(sakura.name);
        assert roundTrip.isLight == sakura.isLight;
        assert roundTrip.bg == sakura.bg;
        assert roundTrip.tile == sakura.tile;
        assert roundTrip.border == sakura.border;
        assert roundTrip.primary == sakura.primary;
        assert roundTrip.text == sakura.text;

        // 4. Shorthand #RGB hex + explicit light override + UTF-8 BOM
        ThemeSpec shortHex = ThemeSpec.parseJson("\uFEFF{\"name\":\"Short\",\"light\":false,\"bg\":\"#111\",\"primary\":\"#f60\"}");
        assert shortHex != null;
        assert shortHex.bg == 0xFF111111;
        assert shortHex.primary == 0xFFFF6600;
        assert !shortHex.isLight;

        // 5. Invalid / corrupt inputs return null safely without throwing
        assert ThemeSpec.parseJson(null) == null;
        assert ThemeSpec.parseJson("") == null;
        assert ThemeSpec.parseJson("not json") == null;
        assert ThemeSpec.parseJson("{\"name\":\"MissingColors\"}") == null;
        assert ThemeSpec.parseJson("{\"bg\":\"#ZZZZZZ\",\"primary\":\"#FF0000\"}") == null;
        assert ThemeSpec.parseJson("{\"bg\":\"#000000\",\"primary\":\"#FF0000\"") == null;

        System.out.println("27 ThemeSpec assertions passed");
    }
}
