package kim.biryeong.minigame.magic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The CC0 Kenney textures used for halos are the files PROVENANCE.md describes, byte for byte. */
class ThirdPartyAssetsTest {
    private static final Path KENNEY = Path.of("tools", "vfx", "third_party", "kenney-particle-pack");

    @Test
    void kenneyFilesMatchTheirRecordedHashes() throws Exception {
        String provenance = Files.readString(KENNEY.resolve("PROVENANCE.md"));
        assertTrue(Files.readString(KENNEY.resolve("LICENSE.txt")).contains("CC0"), "licence text present");
        Matcher row = Pattern.compile("\\| ([a-z_0-9]+\\.png) \\| ([0-9a-f]{64}) \\|").matcher(provenance);
        int files = 0;
        while (row.find()) {
            byte[] bytes = Files.readAllBytes(KENNEY.resolve(row.group(1)));
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            assertEquals(row.group(2), hash, row.group(1));
            files++;
        }
        assertEquals(5, files);
        try (var list = Files.list(KENNEY)) {
            assertEquals(files, list.filter(path -> path.toString().endsWith(".png")).count(), "every png is recorded");
        }
        assertTrue(Files.readString(Path.of("docs", "third-party-assets.md")).contains("Kenney"));
    }
}
