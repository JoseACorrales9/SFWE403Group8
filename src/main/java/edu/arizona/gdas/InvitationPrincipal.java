package edu.arizona.gdas;

import java.io.Serializable;
import java.security.Principal;

/** Credential version binds the session to the invitation code used at sign-in. */
public record InvitationPrincipal(String username, String version) implements Principal, Serializable {
    @Override public String getName() { return username; }
}

