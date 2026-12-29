package dev.blockknight.client.online;

import static dev.blockknight.client.online.Wire.*;

/** Small relay-only smoke test for online roster, incoming invitations and direct-duel acceptance. */
public final class PresenceSmokeTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        PresenceData alice = Relay.dispatchPresence(new PresenceRequest("register", null, "AliceBK", null, 0, null)).data();
        PresenceData bob = Relay.dispatchPresence(new PresenceRequest("register", null, "BobBK", null, 0, null)).data();
        check(alice != null && bob != null, "presence registration");
        PresenceData refreshedAlice = Relay.dispatchPresence(new PresenceRequest("poll", alice.token(), null, null, 0, null)).data();
        check(refreshedAlice.players().size() == 1 && "BobBK".equals(refreshedAlice.players().getFirst().name()), "roster contains peer");

        String bobPublicId = refreshedAlice.players().getFirst().id();
        check(!bobPublicId.equals(bob.token()), "public roster ID is not the private bearer token");
        PresenceResponse sent = Relay.dispatchPresence(new PresenceRequest("invite", alice.token(), null,
                bobPublicId, 5, null));
        check(sent.error() == null, "invitation sent");
        PresenceData bobInbox = Relay.dispatchPresence(new PresenceRequest("poll", bob.token(), null, null, 0, null)).data();
        check(bobInbox.incoming().size() == 1, "incoming invitation delivered");
        IncomingInvite invitation = bobInbox.incoming().getFirst();
        check("AliceBK".equals(invitation.from()) && invitation.minutes() == 5, "invitation details");

        PresenceData accepted = Relay.dispatchPresence(new PresenceRequest("accept", bob.token(), null,
                null, 0, invitation.id())).data();
        check(accepted.acceptedState() != null, "invitee receives seat token");
        check("playing".equals(accepted.acceptedState().phase()), "match starts immediately");

        PresenceData aliceUpdate = Relay.dispatchPresence(new PresenceRequest("poll", alice.token(), null, null, 0, null)).data();
        check(aliceUpdate.updates().size() == 1, "inviter receives acceptance");
        InviteUpdate update = aliceUpdate.updates().getFirst();
        check("accepted".equals(update.status()) && update.state() != null, "inviter receives own seat token");
        check(update.state().token() != null && accepted.acceptedState().token() != null
                && !update.state().token().equals(accepted.acceptedState().token()), "each side has independent session token");

        Relay.dispatchPresence(new PresenceRequest("unregister", bob.token(), null, null, 0, null));
        PresenceData afterDisconnect = Relay.dispatchPresence(new PresenceRequest("poll", alice.token(), null, null, 0, null)).data();
        check(afterDisconnect.players().isEmpty(), "disconnected player disappears from roster");
        PresenceData bobReconnect = Relay.dispatchPresence(new PresenceRequest("register", null, "BobBK", null, 0, null)).data();
        check(bobReconnect != null && !bobReconnect.token().equals(bob.token()), "nickname can reconnect with a fresh token");
        System.out.println("BlockKnight presence smoke test passed");
    }
}
