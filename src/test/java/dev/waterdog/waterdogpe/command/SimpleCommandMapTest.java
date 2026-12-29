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

package dev.waterdog.waterdogpe.command;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SimpleCommandMapTest {

    private final CommandMap commands = new SimpleCommandMap(null, "/");

    @Test
    void unregisterKeepsAnAliasClaimedByAnotherCommand() {
        Command first = command("lobby", "hub");
        commands.registerCommand(first);
        commands.registerCommand(command("spawn", "HUB"));
        assertSame(first, commands.getCommand("hub"));

        commands.unregisterCommand("spawn");
        assertSame(first, commands.getCommand("hub"));
    }

    @Test
    void unregisterAlsoRemovesAliasesAddedAfterRegistration() {
        Command lobby = command("lobby", "hub");
        commands.registerCommand(lobby);
        commands.registerAlias("home", lobby);

        commands.unregisterCommand("lobby");
        assertNull(commands.getCommand("hub"));
        assertNull(commands.getCommand("home"));
    }

    private static Command command(String name, String alias) {
        Command command = mock(Command.class);
        when(command.getName()).thenReturn(name);
        when(command.getAliases()).thenReturn(Set.of(alias));
        return command;
    }
}
