#include "CombinedAngleKalmanFilter.hpp"
#include <algorithm>
#include <sstream>

namespace {
constexpr double kWgs84A = 6378137.0;
constexpr double kWgs84F = 1.0 / 298.257223563;
constexpr double kDegToRad = 3.14159265358979323846 / 180.0;
}

CombinedAngleKalmanFilter::CombinedAngleKalmanFilter(const CombinedAngleKalmanConfig& config)
    : cfg_(config) {
    reset();
}

void CombinedAngleKalmanFilter::reset() {
    kalmanInitialized_ = false;
    acceptedAnchorCount_ = 0;
    point1_ = {0.0, 0.0, 0.0};
    point2_ = {0.0, 0.0, 0.0};
    state_ = {0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
    initializeCovariance();
    lastTime_ = 0.0;
    lastValidAngleTime_ = 0.0;
    consecutiveOutliers_ = 0;
}

bool CombinedAngleKalmanFilter::isFinite(double v) {
    return std::isfinite(v);
}

double CombinedAngleKalmanFilter::sanitizeRadius(double radiusM) {
    if (!std::isfinite(radiusM) || radiusM <= 0.0) return 1000.0;
    return std::max(1.0, radiusM);
}

void CombinedAngleKalmanFilter::setReferencePointEcef(double x, double y, double z, double radiusM) {
    if (!isFinite(x) || !isFinite(y) || !isFinite(z)) {
        disableReferencePoint();
        return;
    }

    cfg_.useReferencePoint = true;
    cfg_.referencePoint = {x, y, z};
    cfg_.referenceRadiusM = sanitizeRadius(radiusM);
    reset();
}

void CombinedAngleKalmanFilter::setReferencePointGeodetic(
    double latitudeDeg,
    double longitudeDeg,
    double altitudeM,
    double radiusM
) {
    if (!isFinite(latitudeDeg) || !isFinite(longitudeDeg) || !isFinite(altitudeM)) {
        disableReferencePoint();
        return;
    }

    const Vec3 ecef = geodeticToEcef(latitudeDeg, longitudeDeg, altitudeM);
    setReferencePointEcef(ecef[0], ecef[1], ecef[2], radiusM);
}

void CombinedAngleKalmanFilter::disableReferencePoint() {
    cfg_.useReferencePoint = false;
    reset();
}

bool CombinedAngleKalmanFilter::isValidPoint(const RtkEcefPoint& p) {
    return isFinite(p.x) && isFinite(p.y) && isFinite(p.z) && isFinite(p.timeSeconds);
}

CombinedAngleKalmanFilter::Vec3 CombinedAngleKalmanFilter::toVec3(const RtkEcefPoint& p) {
    return {p.x, p.y, p.z};
}

CombinedAngleKalmanFilter::Vec3 CombinedAngleKalmanFilter::geodeticToEcef(
    double latitudeDeg,
    double longitudeDeg,
    double altitudeM
) {
    const double lat = latitudeDeg * kDegToRad;
    const double lon = longitudeDeg * kDegToRad;
    const double sinLat = std::sin(lat);
    const double cosLat = std::cos(lat);
    const double sinLon = std::sin(lon);
    const double cosLon = std::cos(lon);

    const double e2 = kWgs84F * (2.0 - kWgs84F);
    const double N = kWgs84A / std::sqrt(1.0 - e2 * sinLat * sinLat);

    const double x = (N + altitudeM) * cosLat * cosLon;
    const double y = (N + altitudeM) * cosLat * sinLon;
    const double z = (N * (1.0 - e2) + altitudeM) * sinLat;
    return {x, y, z};
}

double CombinedAngleKalmanFilter::distance(const Vec3& a, const Vec3& b) {
    const double dx = a[0] - b[0];
    const double dy = a[1] - b[1];
    const double dz = a[2] - b[2];
    return std::sqrt(dx * dx + dy * dy + dz * dz);
}

double CombinedAngleKalmanFilter::dotDiff(const Vec3& point1, const Vec3& point2, const Vec3& point0) {
    // dot((point1 - point2), (point0 - point1))
    return (point1[0] - point2[0]) * (point0[0] - point1[0]) +
           (point1[1] - point2[1]) * (point0[1] - point1[1]) +
           (point1[2] - point2[2]) * (point0[2] - point1[2]);
}

void CombinedAngleKalmanFilter::initializeCovariance() {
    for (auto& row : P_) row.fill(0.0);
    for (int i = 0; i < 6; ++i) P_[i][i] = cfg_.initialCovariance;
}

void CombinedAngleKalmanFilter::initializeKalman(const RtkEcefPoint& p) {
    state_[0] = p.x;
    state_[1] = p.y;
    state_[2] = p.z;
    state_[3] = isFinite(p.vx) ? p.vx : 0.0;
    state_[4] = isFinite(p.vy) ? p.vy : 0.0;
    state_[5] = isFinite(p.vz) ? p.vz : 0.0;

    
    initializeCovariance();
    lastTime_ = p.timeSeconds;
    lastValidAngleTime_ = p.timeSeconds;
    consecutiveOutliers_ = 0;
    kalmanInitialized_ = true;
}

FilterOutput CombinedAngleKalmanFilter::acceptFirstPoint(const RtkEcefPoint& p, const std::string& reason) {
    initializeKalman(p);

    point1_ = toVec3(p);
    if (cfg_.useReferencePoint) {
        point2_ = cfg_.referencePoint;
        acceptedAnchorCount_ = 2;
    } else {
        // Without a reference point, the first point initializes Kalman only.
        // The next accepted point will create the second angle anchor.
        acceptedAnchorCount_ = 1;
    }

    FilterOutput out;
    out.dbscanCluster = 0;
    out.acceptedMeasurement = true;
    out.kalmanMode = KalmanMode::Update;
    out.kalmanX = state_[0];
    out.kalmanY = state_[1];
    out.kalmanZ = state_[2];
    out.status = "valid";
    out.reason = reason.empty() ? "first accepted point" : reason;
    return out;
}

bool CombinedAngleKalmanFilter::passesReferenceGate(const Vec3& p, std::string& reason) const {
    if (!cfg_.useReferencePoint) {
        reason.clear();
        return true;
    }

    const double dRef = distance(p, cfg_.referencePoint);
    if (dRef > cfg_.referenceRadiusM) {
        std::ostringstream oss;
        oss << "far from reference point: " << dRef << "m > " << cfg_.referenceRadiusM << "m";
        reason = oss.str();
        return false;
    }

    reason = "accepted by reference point";
    return true;
}

bool CombinedAngleKalmanFilter::passesAngleDistanceGate(const Vec3& point0, double t0, std::string& reason) {
    if (acceptedAnchorCount_ < 2) {
        // No reference point mode: accept the second point to create the two anchors.
        point2_ = point1_;
        point1_ = point0;
        acceptedAnchorCount_ = 2;
        lastValidAngleTime_ = t0;
        reason = "accepted as second anchor";
        return true;
    }

    const double d21 = distance(point1_, point2_);
    const double d10 = distance(point1_, point0);

    if (d21 == 0.0 || d10 == 0.0) {
        reason = "zero distance in angle calculation";
        return false;
    }

    double a = dotDiff(point1_, point2_, point0) / (d21 * d10);
    a = std::max(-1.0, std::min(1.0, a));
    const double sinA = std::sqrt(std::max(0.0, 1.0 - a * a));

    const double dtAngle = std::max(0.1, t0 - lastValidAngleTime_);
    const double maxLateralError = cfg_.maxSpeedMps * dtAngle;
    const double maxDistance = cfg_.maxSpeedMps * dtAngle + cfg_.distanceMarginM;
    const double lateralError = std::abs(sinA * d10);

    if (lateralError < maxLateralError && d10 < maxDistance) {
        point2_ = point1_;
        point1_ = point0;
        lastValidAngleTime_ = t0;
        reason = "ok";
        return true;
    }

    std::ostringstream oss;
    oss << "angle/distance rejected: lateral=" << lateralError
        << "m, max_lateral=" << maxLateralError
        << "m, d10=" << d10
        << "m, max_distance=" << maxDistance
        << "m, dt_angle=" << dtAngle << "s";
    reason = oss.str();
    return false;
}

void CombinedAngleKalmanFilter::predict(double dt) {
    if (!isFinite(dt) || dt < 0.0) dt = 0.0;
    dt = std::min(dt, cfg_.maxPredictionDt);

    // State prediction using F:
    // x += vx*dt, y += vy*dt, z += vz*dt.
    state_[0] += dt * state_[3];
    state_[1] += dt * state_[4];
    state_[2] += dt * state_[5];

    // P = F P F^T + Q, with F = [[I, dtI], [0, I]].
    Mat6 oldP = P_;
    for (int i = 0; i < 6; ++i) P_[i].fill(0.0);

    // Explicit block form, cheaper and clearer than generic 6x6 multiplications.
    // Pxx' = Pxx + dt*Pvx + dt*Pxv + dt^2*Pvv
    // Pxv' = Pxv + dt*Pvv
    // Pvx' = Pvx + dt*Pvv
    // Pvv' = Pvv
    for (int r = 0; r < 3; ++r) {
        for (int c = 0; c < 3; ++c) {
            P_[r][c]       = oldP[r][c] + dt * oldP[r + 3][c] + dt * oldP[r][c + 3] + dt * dt * oldP[r + 3][c + 3];
            P_[r][c + 3]   = oldP[r][c + 3] + dt * oldP[r + 3][c + 3];
            P_[r + 3][c]   = oldP[r + 3][c] + dt * oldP[r + 3][c + 3];
            P_[r + 3][c+3] = oldP[r + 3][c + 3];
        }
    }

    const double sa2 = cfg_.processSigmaA * cfg_.processSigmaA;
    const double qPos = (dt * dt * dt * dt) / 4.0 * sa2;
    const double qCross = (dt * dt * dt) / 2.0 * sa2;
    const double qVel = (dt * dt) * sa2;

    for (int axis = 0; axis < 3; ++axis) {
        P_[axis][axis] += qPos;
        P_[axis][axis + 3] += qCross;
        P_[axis + 3][axis] += qCross;
        P_[axis + 3][axis + 3] += qVel;
    }
}

bool CombinedAngleKalmanFilter::inverse3x3(const Mat3& A, Mat3& invOut) {
    const double a = A[0][0], b = A[0][1], c = A[0][2];
    const double d = A[1][0], e = A[1][1], f = A[1][2];
    const double g = A[2][0], h = A[2][1], i = A[2][2];

    const double A11 =  (e * i - f * h);
    const double A12 = -(d * i - f * g);
    const double A13 =  (d * h - e * g);
    const double A21 = -(b * i - c * h);
    const double A22 =  (a * i - c * g);
    const double A23 = -(a * h - b * g);
    const double A31 =  (b * f - c * e);
    const double A32 = -(a * f - c * d);
    const double A33 =  (a * e - b * d);

    const double det = a * A11 + b * A12 + c * A13;
    if (std::abs(det) < 1e-12 || !std::isfinite(det)) return false;

    const double invDet = 1.0 / det;
    invOut[0][0] = A11 * invDet; invOut[0][1] = A21 * invDet; invOut[0][2] = A31 * invDet;
    invOut[1][0] = A12 * invDet; invOut[1][1] = A22 * invDet; invOut[1][2] = A32 * invDet;
    invOut[2][0] = A13 * invDet; invOut[2][1] = A23 * invDet; invOut[2][2] = A33 * invDet;
    return true;
}

void CombinedAngleKalmanFilter::updateWithMeasurement(const Vec3& z) {
    // H selects position, so S = P[0:3,0:3] + R.
    Mat3 S{};
    for (int r = 0; r < 3; ++r) {
        for (int c = 0; c < 3; ++c) {
            S[r][c] = P_[r][c];
        }
        S[r][r] += cfg_.measurementVariance;
    }

    Mat3 invS{};
    if (!inverse3x3(S, invS)) {
        // Very unlikely when measurementVariance > 0. Skip update rather than crash.
        return;
    }

    // K = P H^T inv(S). Since H^T selects first 3 columns: K[6x3] = P[:,0:3] invS.
    std::array<std::array<double, 3>, 6> K{};
    for (int r = 0; r < 6; ++r) {
        for (int c = 0; c < 3; ++c) {
            K[r][c] = 0.0;
            for (int k = 0; k < 3; ++k) {
                K[r][c] += P_[r][k] * invS[k][c];
            }
        }
    }

    const double residual[3] = {z[0] - state_[0], z[1] - state_[1], z[2] - state_[2]};
    for (int r = 0; r < 6; ++r) {
        for (int k = 0; k < 3; ++k) {
            state_[r] += K[r][k] * residual[k];
        }
    }

    // P = (I - K H) P. Since H selects first three rows of P.
    Mat6 oldP = P_;
    for (int r = 0; r < 6; ++r) {
        for (int c = 0; c < 6; ++c) {
            double correction = 0.0;
            for (int k = 0; k < 3; ++k) {
                correction += K[r][k] * oldP[k][c];
            }
            P_[r][c] = oldP[r][c] - correction;
        }
    }
}

void CombinedAngleKalmanFilter::kalmanStep(const RtkEcefPoint& p, bool measurementAccepted) {
    const double dt = p.timeSeconds - lastTime_;
    predict(dt);

    if (measurementAccepted) {
        updateWithMeasurement(toVec3(p));
    } else {
        if (consecutiveOutliers_ >= 3) {
            state_[3] *= 0.5;
            state_[4] *= 0.5;
            state_[5] *= 0.5;
        }
        if (consecutiveOutliers_ >= 6) {
            state_[3] = 0.0;
            state_[4] = 0.0;
            state_[5] = 0.0;
        }
    }

    lastTime_ = p.timeSeconds;
}

FilterOutput CombinedAngleKalmanFilter::process(const RtkEcefPoint& p) {
    FilterOutput out;

    if (!isValidPoint(p)) {
        out.dbscanCluster = -1;
        out.acceptedMeasurement = false;
        out.kalmanMode = kalmanInitialized_ ? KalmanMode::Prediction : KalmanMode::NotInitialized;
        out.status = "outlier";
        out.reason = "missing or invalid X/Y/Z/time";
        return out;
    }

    const Vec3 point0 = toVec3(p);

    if (!kalmanInitialized_) {
        std::string refReason;
        if (!passesReferenceGate(point0, refReason)) {
            out.reason = refReason;
            return out;
        }
        return acceptFirstPoint(p, refReason);
    }

    std::string gateReason;
    const bool accepted = passesAngleDistanceGate(point0, p.timeSeconds, gateReason);

    if (accepted) {

        consecutiveOutliers_ = 0;
    } else {
        ++consecutiveOutliers_;
    }

    kalmanStep(p, accepted);

    out.dbscanCluster = accepted ? 0 : -1;
    out.acceptedMeasurement = accepted;
    out.kalmanMode = accepted ? KalmanMode::Update : KalmanMode::Prediction;
    out.kalmanX = state_[0];
    out.kalmanY = state_[1];
    out.kalmanZ = state_[2];
    out.status = accepted ? "valid" : "outlier";
    out.reason = gateReason;
    return out;
}
