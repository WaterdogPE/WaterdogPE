/*
 * Copyright 2022 WaterdogTEAM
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

import dev.waterdog.waterdogpe.ProxyServer;
import dev.waterdog.waterdogpe.network.NetworkMetrics;
import dev.waterdog.waterdogpe.network.connection.TransportProfile;
import dev.waterdog.waterdogpe.network.connection.codec.batch.BedrockBatchDecoder;
import dev.waterdog.waterdogpe.network.connection.codec.batch.BedrockBatchEncoder;
import dev.waterdog.waterdogpe.network.connection.codec.batch.NetherNetFrameCodec;
import dev.waterdog.waterdogpe.network.connection.codec.batch.RakNetFrameCodec;
import dev.waterdog.waterdogpe.network.connection.codec.batch.TransportFrameCodec;
import dev.waterdog.waterdogpe.network.connection.codec.compression.ProxiedCompressionCodec;
import dev.waterdog.waterdogpe.network.connection.codec.packet.BedrockPacketCodec;
import dev.waterdog.waterdogpe.network.connection.codec.packet.BedrockPacketCodec_v1;
import dev.waterdog.waterdogpe.network.connection.codec.packet.BedrockPacketCodec_v2;
import dev.waterdog.waterdogpe.network.connection.codec.packet.BedrockPacketCodec_v3;
import dev.waterdog.waterdogpe.network.connection.peer.ProxiedBedrockPeer;
import io.netty.channel.*;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.cloudburstmc.netty.channel.TransportDisconnectReason;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannel;
import org.cloudburstmc.netty.channel.nethernet.config.NetherChannelMetrics;
import org.cloudburstmc.netty.channel.nethernet.config.NetherChannelOption;
import org.cloudburstmc.netty.channel.raknet.RakChannel;
import org.cloudburstmc.netty.channel.raknet.config.RakChannelMetrics;
import org.cloudburstmc.netty.channel.raknet.config.RakChannelOption;
import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.BedrockSession;
import org.cloudburstmc.protocol.bedrock.data.CompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.*;
import org.cloudburstmc.protocol.common.util.Zlib;

@Log4j2
@AllArgsConstructor
public abstract class ProxiedSessionInitializer<T extends BedrockSession> extends ChannelInitializer<Channel> {
    public static final RakNetFrameCodec RAKNET_FRAME_CODEC = new RakNetFrameCodec();
    public static final NetherNetFrameCodec NETHERNET_FRAME_CODEC = new NetherNetFrameCodec();

    /**
     * NetherNet batching, compression and packet framing follow the same rules as RakNet
     * protocol 11.
     */
    public static final int NETHERNET_CODEC_VERSION = 11;
    public static final BedrockBatchDecoder BATCH_DECODER = new BedrockBatchDecoder();

    public static final CompressionStrategy ZLIB_RAW_STRATEGY = new SimpleCompressionStrategy(new ZlibCompression(Zlib.RAW));
    public static final CompressionStrategy ZLIB_STRATEGY = new SimpleCompressionStrategy(new ZlibCompression(Zlib.DEFAULT));
    public static final CompressionStrategy SNAPPY_STRATEGY = new SimpleCompressionStrategy(new SnappyCompression());
    public static final CompressionStrategy NOOP_STRATEGY = new SimpleCompressionStrategy(new NoopCompression());

    protected final ProxyServer proxy;

    @Override
    protected void initChannel(Channel channel) {
        TransportProfile profile = this.getTransportProfile(channel);
        int rakVersion = profile.codecVersion();

        channel.pipeline()
                .addLast(TransportFrameCodec.NAME, this.getFrameCodec())
                .addLast(CompressionCodec.NAME, new ProxiedCompressionCodec(getCompressionStrategy(this.proxy.getConfiguration().getCompression(), rakVersion, true), false))
                .addLast(BedrockBatchDecoder.NAME, BATCH_DECODER)
                .addLast(BedrockBatchEncoder.NAME, new BedrockBatchEncoder())
                .addLast(BedrockPacketCodec.NAME, getPacketCodec(rakVersion))
                .addLast(BedrockPeer.NAME, new ProxiedBedrockPeer(channel, this::createSession, proxy, profile));
    }

    /**
     * Framing ahead of the compression codec. Registered under {@link TransportFrameCodec#NAME} whatever
     * the transport is, so everything above it can be shared.
     */
    protected ChannelHandler getFrameCodec() {
        return RAKNET_FRAME_CODEC;
    }

    protected TransportProfile getTransportProfile(Channel channel) {
        return TransportProfile.raknet(channel.config().getOption(RakChannelOption.RAK_PROTOCOL_VERSION));
    }

    protected final T createSession(BedrockPeer peer, int subClientId) {
        T session = this.createSession0(peer, subClientId);
        this.initSession(session);
        return session;
    }

    protected abstract T createSession0(BedrockPeer peer, int subClientId);

    protected abstract void initSession(T session);

    public static BedrockPacketCodec getPacketCodec(int rakVersion) {
        return switch (rakVersion) {
            case 7 -> new BedrockPacketCodec_v1();
            case 8 -> new BedrockPacketCodec_v2();
            case 9, 10, 11 -> new BedrockPacketCodec_v3();
            default -> throw new UnsupportedOperationException("Unsupported RakNet protocol version: " + rakVersion);
        };
    }

    public static CompressionStrategy getCompressionStrategy(CompressionAlgorithm algorithm, int rakVersion, boolean initial) {
        return switch (rakVersion) {
            case 7, 8, 9 -> ZLIB_STRATEGY;
            case 10 -> ZLIB_RAW_STRATEGY;
            case 11 -> initial ? NOOP_STRATEGY : getCompressionStrategy(algorithm);
            default -> throw new UnsupportedOperationException("Unsupported RakNet protocol version: " + rakVersion);
        };
    }

    private static CompressionStrategy getCompressionStrategy(CompressionAlgorithm algorithm) {
        if (algorithm == PacketCompressionAlgorithm.ZLIB) {
            return ZLIB_RAW_STRATEGY;
        } else if (algorithm == PacketCompressionAlgorithm.SNAPPY) {
            return SNAPPY_STRATEGY;
        } if (algorithm == PacketCompressionAlgorithm.NONE) {
            return NOOP_STRATEGY;
        } else {
            throw new UnsupportedOperationException("Unsupported compression algorithm: " + algorithm + " Maybe you want to use CompressionStrategy instead?");
        }
    }

    /**
     * Hands a connection the metrics for its leg, including why its transport ends it. Does nothing
     * without metrics.
     */
    public static void installMetrics(Channel channel, NetworkMetrics metrics, NetworkMetrics.Leg leg) {
        if (metrics == null) {
            return;
        }
        channel.attr(NetworkMetrics.ATTRIBUTE).set(metrics);
        if (channel instanceof RakChannel) {
            RakChannelMetrics rakMetrics = metrics.rakMetrics(leg);
            if (rakMetrics != null) {
                channel.config().setOption(RakChannelOption.RAK_METRICS, rakMetrics);
            }
        } else if (channel instanceof NetherNetChannel) {
            NetherChannelMetrics netherMetrics = metrics.netherMetrics(leg);
            if (netherMetrics != null) {
                channel.config().setOption(NetherChannelOption.NETHER_METRICS, netherMetrics);
            }
        }
        // First, so no handler can swallow the reason before it is counted
        channel.pipeline().addFirst(DisconnectReasonRecorder.NAME, new DisconnectReasonRecorder(metrics, leg));
    }

    @RequiredArgsConstructor
    private static class DisconnectReasonRecorder extends ChannelInboundHandlerAdapter {
        static final String NAME = "disconnect-reason-recorder";

        private final NetworkMetrics metrics;
        private final NetworkMetrics.Leg leg;

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object event) {
            if (event instanceof TransportDisconnectReason reason) {
                this.metrics.transportDisconnected(this.leg, ctx.channel(), reason);
            }
            ctx.fireUserEventTriggered(event);
        }
    }
}
