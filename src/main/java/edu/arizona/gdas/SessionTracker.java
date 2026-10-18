package edu.arizona.gdas;

import jakarta.servlet.http.HttpSession;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** Tracks local authenticated sessions so password changes invalidate prior logins. */
@Component
public class SessionTracker {
  private final ConcurrentHashMap<String, ConcurrentHashMap<String, HttpSession>> sessions =
      new ConcurrentHashMap<>();

  public void track(String username, HttpSession session) {
    var userSessions = sessions.computeIfAbsent(username, key -> new ConcurrentHashMap<>());
    userSessions
        .entrySet()
        .removeIf(
            entry -> {
              try {
                entry.getValue().getCreationTime();
                return false;
              } catch (IllegalStateException expired) {
                return true;
              }
            });
    userSessions.put(session.getId(), session);
  }

  public void invalidate(String username) {
    var userSessions = sessions.remove(username);
    if (userSessions == null) return;
    userSessions
        .values()
        .forEach(
            session -> {
              try {
                session.invalidate();
              } catch (IllegalStateException alreadyExpired) {
                /* No action needed. */
              }
            });
  }
}
