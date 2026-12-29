/*
 * Copyright 2026 WaterdogTEAM
 * Licensed under the GNU General Public License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.gnu.org/licenses/old-licenses/gpl-2.0.html
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.waterdog.waterdogpe.utils.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigurationTest {

    @TempDir
    Path directory;

    @Test
    void replacesAndRemovesSectionsAtTheirParent() {
        Configuration config = new YamlConfig(directory.resolve("config.yml"));
        config.set("servers.lobby.port", 19132);
        config.set("servers.hub.port", 19133);

        config.set("servers.lobby", Map.of("port", 19134));
        assertEquals(19134, config.get("servers.lobby.port"));
        config.remove("servers.lobby");
        assertFalse(config.exists("servers.lobby"));
        assertEquals(19133, config.get("servers.hub.port"));

        config.remove("servers");
        assertTrue(config.getKeys().isEmpty());
    }

    @Test
    void removingAnAbsentPathLeavesTheConfigAlone() {
        Configuration config = new YamlConfig(directory.resolve("config.yml"));
        config.set("server", "lobby");

        config.remove("servers.hub.port");
        config.remove("server.port");
        assertEquals(Map.of("server", "lobby"), config.getAll());
    }

    @Test
    void mutationsUseTheSameLiteralKeyAsGet() {
        Configuration config = new YamlConfig(directory.resolve("config.yml"));
        config.getAll().put("server.name", "lobby");

        config.set("server.name", "hub");
        assertEquals("hub", config.get("server.name"));
        config.remove("server.name");
        assertTrue(config.getKeys().isEmpty());
    }
}
