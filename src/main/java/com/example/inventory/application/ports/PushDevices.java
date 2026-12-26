package com.example.inventory.application.ports;

/** The phones that receive push messages: at most one per login. */
public interface PushDevices {

    /**
     * Gives the login this push address instead of an earlier one. Any other login loses it, because a phone belongs to
     * whoever logged in last. Call it inside a transaction.
     *
     * @return false if the login has ended
     */
    boolean register(String sessionId, String installationId);

    /** Does nothing if the login has no phone. */
    void remove(String sessionId);
}
