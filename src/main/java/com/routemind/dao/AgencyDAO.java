package com.routemind.dao;

import com.routemind.database.DBConnection;
import com.routemind.model.Agency;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * JDBC Data Access Object for the feed-scoped {@code agencies} table.
 */
public class AgencyDAO {

    private final DBConnection dbConnection;

    public AgencyDAO(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    public long insert(Agency agency) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return insert(conn, agency);
        }
    }

    public long insert(Connection conn, Agency agency) throws SQLException {
        String sql = "INSERT INTO agencies (feed_id, gtfs_agency_id, agency_name, agency_url, agency_timezone, agency_lang) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, agency.getFeedId());
            ps.setString(2, agency.getGtfsAgencyId());
            ps.setString(3, agency.getAgencyName());
            ps.setString(4, agency.getAgencyUrl());
            ps.setString(5, agency.getAgencyTimezone());
            ps.setString(6, agency.getAgencyLang());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long generatedPk = keys.getLong(1);
                    agency.setAgencyPk(generatedPk);
                    return generatedPk;
                }
            }
        }
        throw new SQLException("Inserting agency failed; no generated key obtained.");
    }

    public boolean update(Agency agency) throws SQLException {
        String sql = "UPDATE agencies SET agency_name = ?, agency_url = ?, agency_timezone = ?, agency_lang = ? "
                + "WHERE agency_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, agency.getAgencyName());
            ps.setString(2, agency.getAgencyUrl());
            ps.setString(3, agency.getAgencyTimezone());
            ps.setString(4, agency.getAgencyLang());
            ps.setLong(5, agency.getAgencyPk());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean delete(long agencyPk) throws SQLException {
        String sql = "DELETE FROM agencies WHERE agency_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, agencyPk);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<Agency> findById(long agencyPk) throws SQLException {
        String sql = "SELECT agency_pk, feed_id, gtfs_agency_id, agency_name, agency_url, agency_timezone, agency_lang "
                + "FROM agencies WHERE agency_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, agencyPk);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Optional<Agency> findByFeedAndGtfsId(long feedId, String gtfsAgencyId) throws SQLException {
        String sql = "SELECT agency_pk, feed_id, gtfs_agency_id, agency_name, agency_url, agency_timezone, agency_lang "
                + "FROM agencies WHERE feed_id = ? AND gtfs_agency_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, feedId);
            ps.setString(2, gtfsAgencyId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<Agency> findAll() throws SQLException {
        String sql = "SELECT agency_pk, feed_id, gtfs_agency_id, agency_name, agency_url, agency_timezone, agency_lang "
                + "FROM agencies ORDER BY agency_pk";
        List<Agency> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(mapRow(rs));
            }
        }
        return results;
    }

    public List<Agency> search(String keyword) throws SQLException {
        String sql = "SELECT agency_pk, feed_id, gtfs_agency_id, agency_name, agency_url, agency_timezone, agency_lang "
                + "FROM agencies WHERE agency_name LIKE ? OR gtfs_agency_id LIKE ? ORDER BY agency_name";
        String pattern = "%" + Objects.requireNonNullElse(keyword, "").trim() + "%";
        List<Agency> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, pattern);
            ps.setString(2, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(mapRow(rs));
                }
            }
        }
        return results;
    }

    private static Agency mapRow(ResultSet rs) throws SQLException {
        Agency agency = new Agency();
        agency.setAgencyPk(rs.getLong("agency_pk"));
        agency.setFeedId(rs.getLong("feed_id"));
        agency.setGtfsAgencyId(rs.getString("gtfs_agency_id"));
        agency.setAgencyName(rs.getString("agency_name"));
        agency.setAgencyUrl(rs.getString("agency_url"));
        agency.setAgencyTimezone(rs.getString("agency_timezone"));
        agency.setAgencyLang(rs.getString("agency_lang"));
        return agency;
    }
}
