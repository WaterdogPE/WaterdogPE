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

package dev.waterdog.waterdogpe.event;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventHandlerTest {

    @Test
    void subscribingAtTheCurrentPriorityDoesNotInterruptDispatch() {
        EventHandler handler = new EventHandler(TestEvent.class, null);
        List<String> calls = new ArrayList<>();
        Consumer<Event> late = event -> calls.add("late");
        handler.subscribe(event -> {
            calls.add("first");
            handler.subscribe(late, EventPriority.NORMAL);
        }, EventPriority.NORMAL);
        handler.subscribe(event -> calls.add("second"), EventPriority.NORMAL);
        handler.subscribe(event -> calls.add("high"), EventPriority.HIGH);

        handler.handle(new TestEvent());
        assertEquals(List.of("first", "second", "high"), calls);

        calls.clear();
        handler.handle(new TestEvent());
        assertEquals(List.of("first", "second", "late", "high"), calls);
    }

    private static class TestEvent extends Event {
    }
}
