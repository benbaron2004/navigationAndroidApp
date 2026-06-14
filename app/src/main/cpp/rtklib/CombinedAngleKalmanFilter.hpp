#pragma once

#include <array>
#include <string>
#include <cmath>
#include <limits>

struct RtkEcefPoint {
    double x = std::numeric_limits<double>::quiet_NaN();
    double y = std::numeric_limits<double>::quiet_NaN();
    double z = std::numeric_limits<double>::quiet_NaN();
    double timeSeconds = std::numeric_limits<double>::quiet_NaN();

    // Velocity from RTKLIB, ECEF m/s. If unavailable, pass 0.
    double vx = 0.0;
    double vy = 0.0;
    double vz = 0.0;
};

enum class KalmanMode {
    NotInitialized,
    Update,
    Prediction
};

struct FilterOutput {
    int dbscanCluster = -1;              // Same convention as Python: 0 valid, -1 outlier.
    bool acceptedMeasurement = false;    // True only when current RTK measurement passed angle/distance gate.
    KalmanMode kalmanMode = KalmanMode::NotInitialized;

    double kalmanX = std::numeric_limits<double>::quiet_NaN();
    double kalmanY = std::numeric_limits<double>::quiet_NaN();
    double kalmanZ = std::numeric_limits<double>::quiet_NaN();

    std::string status = "outlier";
    std::string reason;
};

struct CombinedAngleKalmanConfig {
    double maxSpeedMps = 55.0;           // Same as Python MAX_SPEED_MPS.
    double distanceMarginM = 100.0;      // Same as Python DISTANCE_MARGIN_M.
    double processSigmaA = 1.0;          // Same as Python sig_a.
    double measurementVariance = 49.0;   // Same as Python R = I * 49.
    double initialCovariance = 10.0;     // Same as Python P = I * 10.
    double maxPredictionDt = 1.0;        // Same as Python dt = min(dt, 1.0).

    bool useReferencePoint = true;
    std::array<double, 3> referencePoint = {4443771.79, 3088564.89, 3364319.72};
    double referenceRadiusM = 1000.0;
};

class CombinedAngleKalmanFilter {
public:
    explicit CombinedAngleKalmanFilter(const CombinedAngleKalmanConfig& config = CombinedAngleKalmanConfig());

    // Call once for each NEW RTKLIB solution, in chronological order.
    FilterOutput process(const RtkEcefPoint& point);

    // Resets only the runtime state. Configuration and reference point are kept.
    void reset();
    bool isInitialized() const { return kalmanInitialized_; }

    // Reference point used only to accept the first RTK solution close to the Android network location.
    // These setters also reset the runtime state so old anchors do not mix with a new reference.
    void setReferencePointEcef(double x, double y, double z, double radiusM);
    void setReferencePointGeodetic(double latitudeDeg, double longitudeDeg, double altitudeM, double radiusM);
    void disableReferencePoint();

    const CombinedAngleKalmanConfig& config() const { return cfg_; }

private:
    using Vec3 = std::array<double, 3>;
    using Vec6 = std::array<double, 6>;
    using Mat6 = std::array<std::array<double, 6>, 6>;
    using Mat3 = std::array<std::array<double, 3>, 3>;

    CombinedAngleKalmanConfig cfg_;

    bool kalmanInitialized_ = false;
    int acceptedAnchorCount_ = 0;

    Vec3 point2_{}; // previous accepted anchor
    Vec3 point1_{}; // last accepted anchor

    Vec6 state_{};  // [x, y, z, vx, vy, vz]
    Mat6 P_{};

    double lastTime_ = 0.0;
    double lastValidAngleTime_ = 0.0;
    int consecutiveOutliers_ = 0;

    static bool isFinite(double v);
    static bool isValidPoint(const RtkEcefPoint& p);
    static Vec3 toVec3(const RtkEcefPoint& p);
    static Vec3 geodeticToEcef(double latitudeDeg, double longitudeDeg, double altitudeM);
    static double distance(const Vec3& a, const Vec3& b);
    static double dotDiff(const Vec3& point1, const Vec3& point2, const Vec3& point0);
    static double sanitizeRadius(double radiusM);

    void initializeKalman(const RtkEcefPoint& p);
    void initializeCovariance();

    FilterOutput acceptFirstPoint(const RtkEcefPoint& p, const std::string& reason);
    bool passesReferenceGate(const Vec3& p, std::string& reason) const;
    bool passesAngleDistanceGate(const Vec3& point0, double t0, std::string& reason);

    void predict(double dt);
    void updateWithMeasurement(const Vec3& z);
    void kalmanStep(const RtkEcefPoint& p, bool measurementAccepted);

    static bool inverse3x3(const Mat3& A, Mat3& invOut);
};
