// Example JNI bridge. Adjust package/class name to your Kotlin project.
// This keeps one native CombinedAngleKalmanFilter instance alive between calls.

#include <jni.h>
#include <memory>
#include <algorithm>
#include <cmath>
#include "CombinedAngleKalmanFilter.hpp"

static std::unique_ptr<CombinedAngleKalmanFilter> gFilter;

static CombinedAngleKalmanFilter &ensureFilter()
{
    if (!gFilter)
    {
        CombinedAngleKalmanConfig cfg;
        cfg.useReferencePoint = false; // Kotlin should provide the network-provider reference.
        gFilter = std::make_unique<CombinedAngleKalmanFilter>(cfg);
    }
    return *gFilter;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_rtk_NativeKalman_nativeReset(JNIEnv *, jobject)
{
    if (gFilter)
    {
        gFilter->reset();
    }
    else
    {
        CombinedAngleKalmanConfig cfg;
        cfg.useReferencePoint = false;
        gFilter = std::make_unique<CombinedAngleKalmanFilter>(cfg);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_rtk_NativeKalman_nativeSetReferenceEcef(
    JNIEnv *,
    jobject,
    jdouble x,
    jdouble y,
    jdouble z,
    jdouble radiusM)
{

    CombinedAngleKalmanFilter &filter = ensureFilter();
    filter.setReferencePointEcef(
        static_cast<double>(x),
        static_cast<double>(y),
        static_cast<double>(z),
        static_cast<double>(radiusM));
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_rtk_NativeKalman_nativeSetReferenceGeodetic(
    JNIEnv *,
    jobject,
    jdouble latitudeDeg,
    jdouble longitudeDeg,
    jdouble altitudeM,
    jdouble radiusM)
{

    CombinedAngleKalmanFilter &filter = ensureFilter();
    filter.setReferencePointGeodetic(
        static_cast<double>(latitudeDeg),
        static_cast<double>(longitudeDeg),
        static_cast<double>(altitudeM),
        static_cast<double>(radiusM));
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_rtk_NativeKalman_nativeDisableReferencePoint(JNIEnv *, jobject)
{
    CombinedAngleKalmanFilter &filter = ensureFilter();
    filter.disableReferencePoint();
}

extern "C" JNIEXPORT jdoubleArray JNICALL
Java_com_example_rtk_NativeKalman_nativeProcessEcef(
    JNIEnv *env,
    jobject,
    jdouble x,
    jdouble y,
    jdouble z,
    jdouble timeSeconds,
    jdouble vx,
    jdouble vy,
    jdouble vz)
{

    CombinedAngleKalmanFilter &filter = ensureFilter();

    RtkEcefPoint p;
    p.x = static_cast<double>(x);
    p.y = static_cast<double>(y);
    p.z = static_cast<double>(z);
    p.timeSeconds = static_cast<double>(timeSeconds);
    p.vx = static_cast<double>(vx);
    p.vy = static_cast<double>(vy);
    p.vz = static_cast<double>(vz);

    FilterOutput out = filter.process(p);

    // Return: [kalmanX, kalmanY, kalmanZ, cluster, mode]
    // mode: 0 not initialized, 1 update, 2 prediction
    jdouble values[5];
    values[0] = out.kalmanX;
    values[1] = out.kalmanY;
    values[2] = out.kalmanZ;
    values[3] = static_cast<jdouble>(out.dbscanCluster);
    values[4] = static_cast<jdouble>(out.kalmanMode == KalmanMode::Update ? 1 : out.kalmanMode == KalmanMode::Prediction ? 2
                                                                                                                         : 0);

    jdoubleArray result = env->NewDoubleArray(5);
    env->SetDoubleArrayRegion(result, 0, 5, values);
    return result;
}
