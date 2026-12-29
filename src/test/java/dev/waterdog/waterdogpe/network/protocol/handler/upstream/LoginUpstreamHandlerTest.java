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

package dev.waterdog.waterdogpe.network.protocol.handler.upstream;

import com.google.gson.JsonObject;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.ECDSASigner;
import dev.waterdog.waterdogpe.ProxyServer;
import dev.waterdog.waterdogpe.event.EventManager;
import dev.waterdog.waterdogpe.event.defaults.PlayerAuthenticatedEvent;
import dev.waterdog.waterdogpe.event.defaults.UnauthenticatedLoginEvent;
import dev.waterdog.waterdogpe.logger.MainLogger;
import dev.waterdog.waterdogpe.network.connection.TransportProfile;
import dev.waterdog.waterdogpe.network.connection.codec.compression.CompressionType;
import dev.waterdog.waterdogpe.network.connection.peer.BedrockServerSession;
import dev.waterdog.waterdogpe.network.connection.peer.ProxiedBedrockPeer;
import dev.waterdog.waterdogpe.network.protocol.ProtocolVersion;
import dev.waterdog.waterdogpe.network.protocol.user.HandshakeUtils;
import dev.waterdog.waterdogpe.security.SecurityManager;
import dev.waterdog.waterdogpe.utils.config.proxy.NetworkSettings;
import dev.waterdog.waterdogpe.utils.config.proxy.ProxyConfig;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.Attribute;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChildChannel;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.data.auth.CertificateChainPayload;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.util.EncryptionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * Logins without Xbox Live while online mode is on: refused, unless a plugin approves them.
 */
class LoginUpstreamHandlerTest {

    private static final String NOT_AUTHENTICATED = "disconnectionScreen.notAuthenticated";
    /** Where a login that passed the Xbox check ends in these tests. */
    private static final String REACHED = "reached PlayerAuthenticatedEvent";

    private final ProxyServer proxy = mock(ProxyServer.class);
    private final ProxyConfig config = mock(ProxyConfig.class);
    private final SecurityManager securityManager = mock(SecurityManager.class);
    private final BedrockServerSession session = mock(BedrockServerSession.class);
    private final ProxiedBedrockPeer peer = mock(ProxiedBedrockPeer.class);
    private final List<UnauthenticatedLoginEvent> asked = new ArrayList<>();
    private final List<PlayerAuthenticatedEvent> authenticated = new ArrayList<>();
    private EventManager events;
    private MockedStatic<ProxyServer> instance;

    @BeforeEach
    void setUp() {
        this.instance = mockStatic(ProxyServer.class);
        this.instance.when(ProxyServer::getInstance).thenReturn(this.proxy);
        when(this.config.isOnlineMode()).thenReturn(true);
        when(this.config.getCompression()).thenReturn(CompressionType.ZLIB);
        when(this.config.getBindAddress()).thenReturn(new InetSocketAddress("127.0.0.1", 19132));
        when(this.proxy.getConfiguration()).thenReturn(this.config);
        when(this.proxy.getNetworkSettings()).thenReturn(mock(NetworkSettings.class));
        when(this.proxy.getSecurityManager()).thenReturn(this.securityManager);
        when(this.proxy.getLogger()).thenReturn(mock(MainLogger.class));
        this.events = new EventManager(this.proxy);
        when(this.proxy.getEventManager()).thenReturn(this.events);
        when(this.securityManager.onLoginAttempt(any())).thenReturn(true);
        when(this.session.getSocketAddress()).thenReturn(new InetSocketAddress("127.0.0.1", 50000));
        when(this.session.getPeer()).thenReturn(this.peer);
        when(this.session.isConnected()).thenReturn(true);
        when(this.peer.getChannel()).thenReturn(new EmbeddedChannel());
        when(this.peer.getTransportProfile()).thenReturn(TransportProfile.raknet(11));

        this.events.subscribe(PlayerAuthenticatedEvent.class, event -> {
            this.authenticated.add(event);
            event.setCancelReason(REACHED);
            event.setCancelled(true);
        });
    }

    @AfterEach
    void tearDown() {
        this.events.getThreadedExecutor().shutdown();
        this.instance.close();
    }

    @Test
    void isRefusedWhenNoPluginApproves() throws Exception {
        this.events.subscribe(UnauthenticatedLoginEvent.class, this.asked::add);
        this.login(true);

        assertEquals(1, this.asked.size());
        assertEquals("Steve", this.asked.get(0).getDisplayName());
        assertNotNull(this.asked.get(0).getIdentityPublicKey());
        this.assertRefused();
    }

    @Test
    void goesOnAsAnOfflineLoginWhenApproved() throws Exception {
        this.events.subscribe(UnauthenticatedLoginEvent.class, UnauthenticatedLoginEvent::approve);
        this.login(true);

        verify(this.session).disconnect(REACHED);
        assertFalse(this.authenticated.get(0).getLoginData().isXboxAuthed());
        JsonObject clientData = this.authenticated.get(0).getLoginData().getClientData();
        assertFalse(clientData.has("Waterdog_Auth"));
        assertFalse(clientData.has("Waterdog_MID"));
    }

    @Test
    void isRefusedWhenAHandlerThrowsEvenAfterApproval() throws Exception {
        this.events.subscribe(UnauthenticatedLoginEvent.class, event -> {
            event.approve();
            throw new IllegalStateException("broken plugin");
        });
        this.login(true);
        this.assertRefused();
    }

    @Test
    void cannotBeApprovedWithAForeignClientDataSignature() throws Exception {
        this.events.subscribe(UnauthenticatedLoginEvent.class, event -> {
            this.asked.add(event);
            event.approve();
        });
        this.login(false);

        assertTrue(this.asked.isEmpty());
        this.assertRefused();
    }

    @Test
    void isNotAskedForOverNetherNetWithoutTheTransportIdentity() throws Exception {
        when(this.peer.getTransportProfile()).thenReturn(TransportProfile.NETHERNET);
        // A NetherNet channel that recorded no identity.
        NetherNetChildChannel channel = mock(NetherNetChildChannel.class);
        when(channel.attr(any())).thenReturn(mock(Attribute.class));
        when(this.peer.getChannel()).thenReturn(channel);
        this.events.subscribe(UnauthenticatedLoginEvent.class, event -> {
            this.asked.add(event);
            event.approve();
        });
        this.login(true);

        assertTrue(this.asked.isEmpty());
        this.assertRefused();
    }

    private void assertRefused() {
        assertTrue(this.authenticated.isEmpty());
        verify(this.securityManager).onLoginFailed(any(), any(), isNull(), eq(NOT_AUTHENTICATED));
        verify(this.session).disconnect("Login Failed");
    }

    /** A login with a self-signed chain; its client data signed by the chain's key, or by another. */
    private void login(boolean clientDataSignedByTheLoginKey) throws Exception {
        LoginUpstreamHandler handler = new LoginUpstreamHandler(this.proxy, this.session);
        ProtocolVersion protocol = ProtocolVersion.latest();

        RequestNetworkSettingsPacket settings = new RequestNetworkSettingsPacket();
        settings.setProtocolVersion(protocol.getProtocol());
        handler.handle(settings);

        KeyPair key = EncryptionUtils.createKeyPair();
        String chain = HandshakeUtils.createClientDataChain(key,
                HandshakeUtils.createChainExtraData("Steve", "2535400000000001", UUID.randomUUID())).serialize();
        JsonObject clientData = new JsonObject();
        clientData.addProperty("ServerAddress", "127.0.0.1:19132");
        clientData.addProperty("Waterdog_Auth", true);
        clientData.addProperty("Waterdog_MID", "forged");

        KeyPair signer = clientDataSignedByTheLoginKey ? key : EncryptionUtils.createKeyPair();
        JWSObject jwt = new JWSObject(new JWSHeader(JWSAlgorithm.ES384), new Payload(clientData.toString()));
        jwt.sign(new ECDSASigner((ECPrivateKey) signer.getPrivate()));

        LoginPacket packet = new LoginPacket();
        packet.setProtocolVersion(protocol.getProtocol());
        packet.setAuthPayload(new CertificateChainPayload(List.of(chain), AuthType.SELF_SIGNED));
        packet.setClientJwt(jwt.serialize());
        handler.handle(packet);
    }
}
