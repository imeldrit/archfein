package com.eldrit.archfein.server;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/** PostgreSQL access: a small connection pool and every query the API needs. */
final class Db {
    /** Leaderboards and the SQL that ranks each; only these names are ever put into a query. */
    static final Map<String, String> BOARDS = Map.of(
            "net", "net",
            "gained", "gained",
            "lost", "lost",
            "doubled", "doubled",
            "deleted", "deleted",
            "rolls", "(doubled + deleted)",
            "best_double", "best_double",
            "best_delete", "best_delete",
            "dyes", "dyes");

    record Stats(long doubled, long deleted, double gained, double lost, double net, double bestDouble,
                 double bestDelete, long dyes) {
    }

    record Entry(int rank, UUID uuid, String name, double value) {
    }

    /** What other mod users see over this player's head. */
    record Tag(UUID uuid, String name, String board, double value, int rank, boolean vip, String style) {
    }

    private final String url;
    private final String user;
    private final String password;
    private final BlockingQueue<Connection> pool = new ArrayBlockingQueue<>(8);

    Db(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection take() throws SQLException {
        Connection c = pool.poll();
        if (c != null) {
            try {
                if (c.isValid(2)) return c;
            } catch (SQLException ignored) {
            }
            try {
                c.close();
            } catch (SQLException ignored) {
            }
        }
        return DriverManager.getConnection(url, user, password);
    }

    private void give(Connection c) {
        if (!pool.offer(c)) {
            try {
                c.close();
            } catch (SQLException ignored) {
            }
        }
    }

    interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    <T> T with(Work<T> work) throws SQLException {
        Connection c = take();
        try {
            T result = work.run(c);
            give(c);
            return result;
        } catch (SQLException e) {
            try {
                c.close();
            } catch (SQLException ignored) {
            }
            throw e;
        }
    }

    void migrate() throws SQLException {
        with(c -> {
            try (Statement s = c.createStatement()) {
                s.execute("""
                        CREATE TABLE IF NOT EXISTS players (
                            uuid          uuid PRIMARY KEY,
                            name          text NOT NULL,
                            share         boolean NOT NULL DEFAULT false,
                            doubled       bigint NOT NULL DEFAULT 0,
                            deleted       bigint NOT NULL DEFAULT 0,
                            gained        double precision NOT NULL DEFAULT 0,
                            lost          double precision NOT NULL DEFAULT 0,
                            net           double precision NOT NULL DEFAULT 0,
                            best_double   double precision NOT NULL DEFAULT 0,
                            best_delete   double precision NOT NULL DEFAULT 0,
                            dyes          bigint NOT NULL DEFAULT 0,
                            nametag_board text NOT NULL DEFAULT 'none',
                            vip           boolean NOT NULL DEFAULT false,
                            vip_style     text,
                            vip_by        uuid,
                            vip_at        timestamptz,
                            updated_at    timestamptz NOT NULL DEFAULT now()
                        )""");
                s.execute("""
                        CREATE TABLE IF NOT EXISTS sessions (
                            token_hash bytea PRIMARY KEY,
                            uuid       uuid NOT NULL,
                            expires_at timestamptz NOT NULL
                        )""");
                s.execute("CREATE INDEX IF NOT EXISTS sessions_expiry ON sessions (expires_at)");
                for (String column : List.of("net", "gained", "lost", "doubled", "deleted", "best_double",
                        "best_delete", "dyes")) {
                    s.execute("CREATE INDEX IF NOT EXISTS players_" + column + " ON players (" + column
                            + " DESC) WHERE share");
                }
            }
            return null;
        });
    }

    void upsertPlayer(UUID uuid, String name) throws SQLException {
        with(c -> {
            try (PreparedStatement p = c.prepareStatement("""
                    INSERT INTO players (uuid, name) VALUES (?, ?)
                    ON CONFLICT (uuid) DO UPDATE SET name = excluded.name""")) {
                p.setObject(1, uuid);
                p.setString(2, name);
                p.executeUpdate();
            }
            return null;
        });
    }

    void saveSession(byte[] hash, UUID uuid, Instant expires) throws SQLException {
        with(c -> {
            try (PreparedStatement p = c.prepareStatement(
                    "INSERT INTO sessions (token_hash, uuid, expires_at) VALUES (?, ?, ?)")) {
                p.setBytes(1, hash);
                p.setObject(2, uuid);
                p.setTimestamp(3, Timestamp.from(expires));
                p.executeUpdate();
            }
            try (Statement s = c.createStatement()) {
                s.executeUpdate("DELETE FROM sessions WHERE expires_at < now()");
            }
            return null;
        });
    }

    UUID sessionOwner(byte[] hash) throws SQLException {
        return with(c -> {
            try (PreparedStatement p = c.prepareStatement(
                    "SELECT uuid FROM sessions WHERE token_hash = ? AND expires_at > now()")) {
                p.setBytes(1, hash);
                try (ResultSet r = p.executeQuery()) {
                    return r.next() ? (UUID) r.getObject(1) : null;
                }
            }
        });
    }

    void saveStats(UUID uuid, Stats s) throws SQLException {
        with(c -> {
            try (PreparedStatement p = c.prepareStatement("""
                    UPDATE players SET share = true, doubled = ?, deleted = ?, gained = ?, lost = ?, net = ?,
                        best_double = ?, best_delete = ?, dyes = ?, updated_at = now()
                    WHERE uuid = ?""")) {
                p.setLong(1, s.doubled());
                p.setLong(2, s.deleted());
                p.setDouble(3, s.gained());
                p.setDouble(4, s.lost());
                p.setDouble(5, s.net());
                p.setDouble(6, s.bestDouble());
                p.setDouble(7, s.bestDelete());
                p.setLong(8, s.dyes());
                p.setObject(9, uuid);
                p.executeUpdate();
            }
            return null;
        });
    }

    /** Takes a player off the leaderboards (they turned sharing off). */
    void stopSharing(UUID uuid) throws SQLException {
        with(c -> {
            try (PreparedStatement p = c.prepareStatement(
                    "UPDATE players SET share = false, nametag_board = 'none' WHERE uuid = ?")) {
                p.setObject(1, uuid);
                p.executeUpdate();
            }
            return null;
        });
    }

    void setNametagBoard(UUID uuid, String board) throws SQLException {
        with(c -> {
            try (PreparedStatement p = c.prepareStatement("UPDATE players SET nametag_board = ? WHERE uuid = ?")) {
                p.setString(1, board);
                p.setObject(2, uuid);
                p.executeUpdate();
            }
            return null;
        });
    }

    List<Entry> leaderboard(String board, int limit) throws SQLException {
        String expr = BOARDS.get(board);
        return with(c -> {
            List<Entry> list = new ArrayList<>();
            try (PreparedStatement p = c.prepareStatement("SELECT uuid, name, " + expr + " AS v, rank() OVER (ORDER BY "
                    + expr + " DESC) FROM players WHERE share ORDER BY v DESC LIMIT ?")) {
                p.setInt(1, limit);
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        list.add(new Entry(r.getInt(4), (UUID) r.getObject(1), r.getString(2), r.getDouble(3)));
                    }
                }
            }
            return list;
        });
    }

    /** Nametag lines and VIP styles for the given players (only mod users have rows). */
    List<Tag> tags(List<UUID> uuids) throws SQLException {
        return with(c -> {
            List<Tag> tags = new ArrayList<>();
            Map<String, List<UUID>> byBoard = new HashMap<>();
            try (PreparedStatement p = c.prepareStatement(
                    "SELECT uuid, name, nametag_board, vip, vip_style, share FROM players WHERE uuid = ANY (?)")) {
                p.setArray(1, c.createArrayOf("uuid", uuids.toArray()));
                Map<UUID, Object[]> rows = new HashMap<>();
                try (ResultSet r = p.executeQuery()) {
                    while (r.next()) {
                        UUID id = (UUID) r.getObject(1);
                        String board = r.getBoolean(6) ? r.getString(3) : "none";
                        rows.put(id, new Object[]{r.getString(2), board, r.getBoolean(4), r.getString(5)});
                        if (BOARDS.containsKey(board)) byBoard.computeIfAbsent(board, k -> new ArrayList<>()).add(id);
                    }
                }
                Map<UUID, double[]> ranked = new HashMap<>();
                for (var e : byBoard.entrySet()) {
                    String expr = BOARDS.get(e.getKey());
                    try (PreparedStatement q = c.prepareStatement("SELECT uuid, v, rk FROM (SELECT uuid, " + expr
                            + " AS v, rank() OVER (ORDER BY " + expr + " DESC) AS rk FROM players WHERE share) t "
                            + "WHERE uuid = ANY (?)")) {
                        q.setArray(1, c.createArrayOf("uuid", e.getValue().toArray()));
                        try (ResultSet r = q.executeQuery()) {
                            while (r.next()) ranked.put((UUID) r.getObject(1), new double[]{r.getDouble(2), r.getInt(3)});
                        }
                    }
                }
                for (var e : rows.entrySet()) {
                    Object[] row = e.getValue();
                    double[] rank = ranked.get(e.getKey());
                    String board = rank == null ? "none" : (String) row[1];
                    tags.add(new Tag(e.getKey(), (String) row[0], board, rank == null ? 0 : rank[0],
                            rank == null ? 0 : (int) rank[1], (Boolean) row[2], (Boolean) row[2] ? (String) row[3] : null));
                }
            }
            return tags;
        });
    }

    boolean isVip(UUID uuid) throws SQLException {
        return with(c -> {
            try (PreparedStatement p = c.prepareStatement("SELECT vip FROM players WHERE uuid = ?")) {
                p.setObject(1, uuid);
                try (ResultSet r = p.executeQuery()) {
                    return r.next() && r.getBoolean(1);
                }
            }
        });
    }

    void setVip(UUID uuid, String name, boolean vip, UUID by) throws SQLException {
        with(c -> {
            try (PreparedStatement p = c.prepareStatement("""
                    INSERT INTO players (uuid, name, vip, vip_by, vip_at) VALUES (?, ?, ?, ?, now())
                    ON CONFLICT (uuid) DO UPDATE SET vip = excluded.vip, vip_by = excluded.vip_by, vip_at = now()""")) {
                p.setObject(1, uuid);
                p.setString(2, name);
                p.setBoolean(3, vip);
                p.setObject(4, by);
                p.executeUpdate();
            }
            return null;
        });
    }

    void setVipStyle(UUID uuid, String styleJson) throws SQLException {
        with(c -> {
            try (PreparedStatement p = c.prepareStatement("UPDATE players SET vip_style = ? WHERE uuid = ? AND vip")) {
                p.setString(1, styleJson);
                p.setObject(2, uuid);
                p.executeUpdate();
            }
            return null;
        });
    }

    record VipStyleRow(String name, String style) {
    }

    /** Every VIP who has saved a style. */
    List<VipStyleRow> vipStyles() throws SQLException {
        return with(c -> {
            List<VipStyleRow> rows = new ArrayList<>();
            try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                    "SELECT name, vip_style FROM players WHERE vip AND vip_style IS NOT NULL ORDER BY lower(name)")) {
                while (r.next()) rows.add(new VipStyleRow(r.getString(1), r.getString(2)));
            }
            return rows;
        });
    }

    List<String> vipNames() throws SQLException {
        return with(c -> {
            List<String> names = new ArrayList<>();
            try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                    "SELECT name FROM players WHERE vip ORDER BY lower(name)")) {
                while (r.next()) names.add(r.getString(1));
            }
            return names;
        });
    }
}
