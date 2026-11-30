package edu.arizona.gdas;

import java.io.Serializable;
import java.security.Principal;

/** Pins a login to the password version that authenticated it, without retaining a password hash. */
public record AccountPrincipal(String username, String credentialVersion) implements Principal, Serializable {
    @Override public String getName() { return username; }
}

