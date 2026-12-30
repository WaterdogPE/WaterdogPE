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

package dev.waterdog.waterdogpe.event.defaults;

import com.google.gson.JsonObject;
import dev.waterdog.waterdogpe.event.Event;
import dev.waterdog.waterdogpe.network.connection.ProxiedConnection;
import dev.waterdog.waterdogpe.network.protocol.ProtocolVersion;
import dev.waterdog.waterdogpe.network.protocol.user.HandshakeEntry;
import lombok.AccessLevel;
import lombok.Getter;

import java.net.InetSocketAddress;
import java.security.interfaces.ECPublicKey;
import java.util.UUID;

/**
 * Called for a login that online mode is about to refuse because Xbox Live did not sign it. It is refused unless a
 * handler calls {@link #approve()}, for plugins that bring in players of their own: from another edition, or with
 * their own authentication. It is not called with online_mode off, nor for a login whose client data its identity
 * key did not sign. If any handler throws, the login is refused.
 * <p>
 * The XUID, UUID, name and client data are only what the sender claims, so approve on a credential of your own that is
 * bound to the identity key. Over NetherNet that key has also opened the connection; over RakNet the sender proves it
 * holds the key only in the encryption handshake that follows (upstream_encryption).
 * <p>
 * An approved login continues as an offline one: {@link PreClientDataSetEvent}, where its data can be changed, and
 * {@link PlayerAuthenticatedEvent} follow on the same thread, and it is not marked as Xbox authenticated.
 */
@Getter
public class UnauthenticatedLoginEvent extends Event {

    private final ProxiedConnection connection;
    private final InetSocketAddress address;
    private final ECPublicKey identityPublicKey;
    private final JsonObject clientData;
    private final String xuid;
    private final UUID uuid;
    private final String displayName;
    private final ProtocolVersion protocol;

    @Getter(AccessLevel.NONE)
    private boolean approved;
    @Getter(AccessLevel.NONE)
    private boolean failed;

    public UnauthenticatedLoginEvent(HandshakeEntry handshake, ProxiedConnection connection, InetSocketAddress address) {
        this.connection = connection;
        this.address = address;
        this.identityPublicKey = handshake.getIdentityPublicKey();
        this.clientData = handshake.getClientData();
        this.xuid = handshake.getXuid();
        this.uuid = handshake.getUuid();
        this.displayName = handshake.getDisplayName();
        this.protocol = handshake.getProtocol();
    }

    /**
     * Lets this login in.
     */
    public void approve() {
        this.approved = true;
    }

    public boolean isApproved() {
        return this.approved && !this.failed;
    }

    @Override
    protected void onHandlerFailure(Throwable failure) {
        this.failed = true;
    }
}
