package edu.arizona.gdas;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

final class Database {
  private Database() {}

  static long insert(JdbcTemplate db, String sql, Object... args) {
    var keys = new GeneratedKeyHolder();
    db.update(
        connection -> {
          var statement = connection.prepareStatement(sql, new String[] {"id"});
          for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
          return statement;
        },
        keys);
    return keys.getKey().longValue();
  }
}
