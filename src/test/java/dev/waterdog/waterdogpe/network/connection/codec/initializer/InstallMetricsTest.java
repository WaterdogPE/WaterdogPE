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

package dev.waterdog.waterdogpe.network.connection.codec.initializer;

import dev.waterdog.waterdogpe.network.NetworkMetrics;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import org.cloudburstmc.netty.channel.TransportDisconnectReason;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

public class InstallMetricsTest {

    @Test
    void countsTheReasonEvenWhenALaterHandlerSwallowsIt() {
        Recording metrics = new Recording();
        EmbeddedChannel channel = new EmbeddedChannel(new Swallow());

        ProxiedSessionInitializer.installMetrics(channel, metrics, NetworkMetrics.Leg.DOWNSTREAM);
        channel.pipeline().fireUserEventTriggered(TransportDisconnectReason.TIMED_OUT);

        assertEquals(List.of("DOWNSTREAM TIMED_OUT"), metrics.disconnects);
        assertSame(channel, metrics.channel);
        assertSame(metrics, channel.attr(NetworkMetrics.ATTRIBUTE).get());
    }

    @Test
    void passesEveryEventOn() {
        Recording metrics = new Recording();
        Swallow later = new Swallow();
        EmbeddedChannel channel = new EmbeddedChannel(later);

        ProxiedSessionInitializer.installMetrics(channel, metrics, NetworkMetrics.Leg.UPSTREAM);
        channel.pipeline().fireUserEventTriggered(TransportDisconnectReason.CONNECTION_LOST);
        channel.pipeline().fireUserEventTriggered("other");

        assertEquals(List.of("UPSTREAM CONNECTION_LOST"), metrics.disconnects);
        assertEquals(List.of(TransportDisconnectReason.CONNECTION_LOST, "other"), later.events);
    }

    @Test
    void installsNothingWithoutMetrics() {
        EmbeddedChannel channel = new EmbeddedChannel();
        int handlers = channel.pipeline().names().size();

        ProxiedSessionInitializer.installMetrics(channel, null, NetworkMetrics.Leg.UPSTREAM);

        assertEquals(handlers, channel.pipeline().names().size());
        assertNull(channel.attr(NetworkMetrics.ATTRIBUTE).get());
    }

    private static class Recording implements NetworkMetrics {
        final List<String> disconnects = new ArrayList<>();
        Channel channel;

        @Override
        public void transportDisconnected(Leg leg, Channel channel, TransportDisconnectReason reason) {
            this.disconnects.add(leg + " " + reason);
            this.channel = channel;
        }
    }

    /** Swallows user events, as ClientEventHandler does. */
    private static class Swallow extends ChannelInboundHandlerAdapter {
        final List<Object> events = new ArrayList<>();

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object event) {
            this.events.add(event);
        }
    }
}
