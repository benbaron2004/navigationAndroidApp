// #include <jni.h>
// #include <android/log.h>
// #include <cstring>
// #include <mutex>

// // Include the master RTKLIB header
// extern "C"
// {
// #include "rtklib/rtklib.h"
// }

// #include "rtklib/CombinedAngleKalmanFilter.hpp"

// #define LOG_TAG "RTKLIB_BRIDGE"
// #define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
// #define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// // Global instance of the RTK server
// rtksvr_t svr;

// static CombinedAngleKalmanFilter g_kalmanFilter;
// static std::mutex g_kalmanMutex;

// static double solutionTimeToContinuousGpsSeconds(const gtime_t &t)
// {
//     int week = 0;
//     const double tow = time2gpst(t, &week);
//     return static_cast<double>(week) * 604800.0 + tow;
// }

// extern "C" JNIEXPORT jboolean

//     JNICALL
//     Java_com_example_benapp_rtk_RtkEngine_startRtkServer(JNIEnv
//                                                              *env,
//                                                          jobject thiz,
//                                                          jstring geoid_path_j,
//                                                          jstring trace_path_j)
// {

//     // --> ADD THIS BLOCK TO START TRACING <--
//     const char *trace_path = env->GetStringUTFChars(trace_path_j, nullptr);
//     if (trace_path != nullptr &&
//         strlen(trace_path) > 0)
//     {
//         traceopen(trace_path);
//         tracelevel(3); // Set trace level (0-5, higher = more verbose)
//         LOGI("Tracing started at: %s", trace_path);
//         env->ReleaseStringUTFChars(trace_path_j, trace_path);
//     }

//     // 1. Initialize the server
//     if (!rtksvrinit(&svr))
//     {
//         LOGE("Failed to initialize RTK server");
//         return JNI_FALSE;
//     }
//     {
//         std::lock_guard<std::mutex> lock(g_kalmanMutex);
//         g_kalmanFilter.

//             reset();
//     }

//     // 2. Configure Processing Options (prcopt_t)
//     prcopt_t prcopt = prcopt_default;
//     prcopt.mode = PMODE_SINGLE;                                      // Kinematic RTK mode (moving rover)
//     prcopt.sateph = EPHOPT_BRDC;                                     // Use broadcast ephemeris for all constellations
//     prcopt.navsys = SYS_GPS | SYS_GLO | SYS_GAL | SYS_CMP | SYS_SBS; // Enable all systems
//     prcopt.nf = 3;                                                   // 3 Frequencies (L1, L2, L5)
//     prcopt.sbascorr = 0;                                             // Enable SBAS corrections
//     prcopt.elmin = 15.0 * D2R;                                       // 15 degree elevation mask
//     prcopt.tidecorr = 0;                                             // 0 = Disable Earth Tide Correction
//     prcopt.ionoopt = IONOOPT_BRDC;
//     prcopt.tropopt = TROPOPT_SAAS;
//     prcopt.codesmooth = 1;

//     // 3. Load the Geoid File for accurate Mean Sea Level altitudes
//     const char *geoid_path = env->GetStringUTFChars(geoid_path_j, nullptr);
//     if (geoid_path != nullptr &&
//         strlen(geoid_path) > 0)
//     {
//         LOGI("Loading Geoid file from: %s", geoid_path);
//         opengeoid(GEOID_EGM96_M150, geoid_path);
//         env->ReleaseStringUTFChars(geoid_path_j, geoid_path);
//     }
//     else
//     {
//         LOGE("Geoid path is empty, altitudes will be ellipsoidal.");
//     }

//     // 4. Configure Server Stream Settings
//     int strs[8] = {0};    // Stream types
//     int formats[3] = {0}; // Stream formats
//     const char *paths[8] = {"", "", "", "", "", "", "", ""};
//     const char *cmds[3] = {nullptr, nullptr, nullptr};
//     const char *cmds_periodic[3] = {nullptr, nullptr, nullptr};
//     const char *rcvopts[3] = {"", "", ""};

//     // Rover Input (Index 0)
//     strs[0] = STR_MEMBUF;    // Push bytes from Kotlin into memory
//     formats[0] = STRFMT_UBX; // Expect u-blox format from phone GNSS

//     // Base Station NTRIP Input (Index 1)
//     strs[1] = STR_MEMBUF;      // Push bytes from Kotlin into memory
//     formats[1] = STRFMT_RTCM3; // Expect RTCM Version 3 from server

//     // 5. Solution Options
//     solopt_t solopt[2] = {solopt_default, solopt_default};
//     solopt[0].posf = SOLF_LLH; // Output Latitude/Longitude/Height
//     solopt[0].height = 1;      // 1 = Output Geodetic (MSL) height instead of Ellipsoidal

//     // 6. Start the background RTK server thread
//     char errmsg[2048] = "";
//     double nmeapos[3] = {0};

//     // Server cycle = 100ms, buffer = 32768 bytes
//     if (!rtksvrstart(&svr,
//                      100, 32768, strs, paths, formats, 2, cmds, cmds_periodic,
//                      rcvopts, 0, 0, nmeapos, &prcopt, solopt, nullptr, errmsg))
//     {
//         LOGE("Failed to start RTK server: %s", errmsg);
//         return JNI_FALSE;
//     }

//     LOGI("RTK Server started successfully");
//     return JNI_TRUE;
// }

// extern "C" JNIEXPORT void JNICALL
// Java_com_example_benapp_rtk_RtkEngine_feedRoverData(JNIEnv
//                                                         *env,
//                                                     jobject thiz,
//                                                     jbyteArray data)
// {
//     jsize len = env->GetArrayLength(data);
//     jbyte *c_data = env->GetByteArrayElements(data, nullptr);

//     // Push UBX bytes to Stream 0 (Rover)
//     strwrite(&svr
//                   .stream[0],
//              (unsigned char *)c_data, len);

//     env->ReleaseByteArrayElements(data, c_data,
//                                   JNI_ABORT); // Prevent memory leak
// }

// extern "C" JNIEXPORT void JNICALL
// Java_com_example_benapp_rtk_RtkEngine_feedBaseData(JNIEnv
//                                                        *env,
//                                                    jobject thiz,
//                                                    jbyteArray data)
// {
//     jsize len = env->GetArrayLength(data);
//     jbyte *c_data = env->GetByteArrayElements(data, nullptr);

//     // Push RTCM3 bytes to Stream 1 (Base/NTRIP)
//     strwrite(&svr
//                   .stream[1],
//              (unsigned char *)c_data, len);

//     env->ReleaseByteArrayElements(data, c_data,
//                                   JNI_ABORT); // Prevent memory leak
// }

// // extern "C" JNIEXPORT jdoubleArray JNICALL
// // Java_com_example_benapp_rtk_RtkEngine_getSolution(JNIEnv *env, jobject thiz)
// // {
// //     jdoubleArray result = env->NewDoubleArray(6);
// //     jdouble out[6] = {0.0, 0.0, 0.0, 0.0, 0.0, 0.0};

// //     rtksvrlock(&svr);

// //     if (svr.rtk.sol.stat != SOLQ_NONE)
// //     {
// //         double pos[3];
// //         // Convert ECEF X,Y,Z to Lat, Lon, Height
// //         ecef2pos(svr.rtk.sol.rr, pos);

// //         // Convert radians to degrees
// //         out[0] = pos[0] * R2D; // Latitude
// //         out[1] = pos[1] * R2D; // Longitude

// //         // Subtract geoid separation to get Mean Sea Level
// //         out[2] = pos[2] - geoidh(pos);

// //         out[3] = (double)svr.rtk.sol.stat;  // 1=Fix, 2=Float, 5=Single(SPP)
// //         out[4] = (double)svr.rtk.sol.ns;    // Number of valid satellites
// //         out[5] = (double)svr.rtk.sol.ratio; // AR Ratio (confidence for FIX)
// //     }

// //     rtksvrunlock(&svr);

// //     env->SetDoubleArrayRegion(result,
// //                               0, 6, out);
// //     return result;
// // }

// extern "C" JNIEXPORT void JNICALL
// Java_com_example_benapp_rtk_RtkEngine_resetKalmanFilter(JNIEnv *env, jobject thiz)
// {
//     std::lock_guard<std::mutex> lock(g_kalmanMutex);
//     g_kalmanFilter.

//         reset();

//     LOGI("Kalman filter reset");
// }

// extern "C" JNIEXPORT void JNICALL
// Java_com_example_benapp_rtk_RtkEngine_setKalmanReferenceEcef(
//     JNIEnv *env,
//     jobject thiz,
//     jdouble x,
//     jdouble
//         y,
//     jdouble z,
//     jdouble
//         radiusM)
// {
//     std::lock_guard<std::mutex> lock(g_kalmanMutex);
//     g_kalmanFilter.setReferencePointEcef(x, y, z, radiusM);
//     LOGI("Kalman reference ECEF set: x=%.3f y=%.3f z=%.3f radius=%.1f", x, y, z, radiusM);
// }

// extern "C" JNIEXPORT void JNICALL
// Java_com_example_benapp_rtk_RtkEngine_setKalmanReferenceLocation(
//     JNIEnv *env,
//     jobject thiz,
//     jdouble latitudeDeg,
//     jdouble
//         longitudeDeg,
//     jdouble altitudeM,
//     jdouble
//         radiusM)
// {
//     std::lock_guard<std::mutex> lock(g_kalmanMutex);
//     g_kalmanFilter.setReferencePointGeodetic(latitudeDeg, longitudeDeg, altitudeM, radiusM);
//     LOGI("Kalman reference location set: lat=%.8f lon=%.8f alt=%.2f radius=%.1f",
//          latitudeDeg, longitudeDeg, altitudeM, radiusM);
// }

// extern "C" JNIEXPORT void JNICALL
// Java_com_example_benapp_rtk_RtkEngine_disableKalmanReferencePoint(JNIEnv *env,
//                                                                   jobject thiz)
// {
//     std::lock_guard<std::mutex> lock(g_kalmanMutex);
//     g_kalmanFilter.disableReferencePoint();

//     LOGI("Kalman reference point disabled");
// }

// // --- STUBS for clean compilation ---
// extern "C"
// {

//     static int kalmanModeToDouble(KalmanMode mode)
//     {
//         switch (mode)
//         {
//         case KalmanMode::Update:
//             return 1;
//         case KalmanMode::Prediction:
//             return 2;
//         case KalmanMode::NotInitialized:
//         default:
//             return 0;
//         }
//     }

//     extern "C" JNIEXPORT jdoubleArray JNICALL
//     Java_com_example_benapp_rtk_RtkEngine_getSolution(JNIEnv *env, jobject thiz)
//     {
//         jdoubleArray result = env->NewDoubleArray(11);
//         jdouble out[11] = {0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 0.0, 0.0, 0.0};

//         sol_t solCopy{};
//         bool hasSolution = false;

//         rtksvrlock(&svr);
//         if (svr.rtk.sol.stat != SOLQ_NONE)
//         {
//             solCopy = svr.rtk.sol;
//             hasSolution = true;
//         }
//         rtksvrunlock(&svr);

//         if (hasSolution)
//         {
//             double rawPos[3];
//             ecef2pos(solCopy
//                          .rr,
//                      rawPos);

//             out[8] = rawPos[0] * R2D;
//             out[9] = rawPos[1] * R2D;
//             out[10] = rawPos[2] -
//                       geoidh(rawPos);

//             RtkEcefPoint p;
//             p.x = solCopy.rr[0];
//             p.y = solCopy.rr[1];
//             p.z = solCopy.rr[2];
//             p.vx = solCopy.rr[3];
//             p.vy = solCopy.rr[4];
//             p.vz = solCopy.rr[5];
//             p.timeSeconds = solutionTimeToContinuousGpsSeconds(solCopy.time);

//             FilterOutput filtered;
//             {
//                 std::lock_guard<std::mutex> lock(g_kalmanMutex);
//                 filtered = g_kalmanFilter.process(p);
//             }

//             double ecefForOutput[3] = {
//                 solCopy.rr[0],
//                 solCopy.rr[1],
//                 solCopy.rr[2]};

//             if (
//                 std::isfinite(filtered
//                                   .kalmanX) &&
//                 std::isfinite(filtered
//                                   .kalmanY) &&
//                 std::isfinite(filtered
//                                   .kalmanZ))
//             {
//                 ecefForOutput[0] = filtered.kalmanX;
//                 ecefForOutput[1] = filtered.kalmanY;
//                 ecefForOutput[2] = filtered.kalmanZ;
//             }

//             double filteredPos[3];
//             ecef2pos(ecefForOutput, filteredPos);

//             out[0] = filteredPos[0] * R2D;
//             out[1] = filteredPos[1] * R2D;
//             out[2] = filteredPos[2] -
//                      geoidh(filteredPos);

//             out[3] = static_cast<double>(solCopy
//                                              .stat);
//             out[4] = static_cast<double>(solCopy
//                                              .ns);
//             out[5] = static_cast<double>(solCopy
//                                              .ratio);
//             out[6] = static_cast<double>(filtered
//                                              .dbscanCluster);
//             out[7] = static_cast<double>(kalmanModeToDouble(filtered.kalmanMode));
//         }

//         env->SetDoubleArrayRegion(result,
//                                   0, 11, out);
//         return result;
//     }

//     extern "C" JNIEXPORT void JNICALL
//     Java_com_example_benapp_rtk_RtkEngine_stopRtkServer(JNIEnv
//                                                             *env,
//                                                         jobject thiz)
//     {
//         const char *cmds[3] = {nullptr, nullptr, nullptr};
//         rtksvrstop(&svr, cmds);

//         traceclose();

//         {
//             std::lock_guard<std::mutex> lock(g_kalmanMutex);
//             g_kalmanFilter.

//                 reset();
//         }

//         LOGI("RTK Server stopped");
//     }

//     // Satisfies rtkpos.c without needing ppp.c
//     int pppoutstat(rtk_t *rtk, char *s) { return 0; }

//     // Satisfies rtkpos.c if it asks for precise ephemeris (not needed for standard RTK)
//     int readpreceph(const char *f, prcopt_t *p, nav_t *n) { return 0; }

//     int pppnx(const prcopt_t *opt) { return 0; }

//     void pppos(rtk_t *rtk, const obsd_t *obs, int n, const nav_t *nav) {}

//     void tidedisp(gtime_t tutc, const double *rr, int opt, const erp_t *erp,
//                   const double odisp[2][11][3], double *dr)
//     {
//         // Do nothing. Sets displacement to zero.
//         for (int i = 0; i < 3; i++)
//             dr[i] = 0.0;
//     }

//     void satantoff(gtime_t time, const double *rs, int sat, const nav_t *nav,
//                    double *dant) {}

//     void readsp3(const char *file, nav_t *nav, int opt) {}

//     int readrnxc(const char *file, nav_t *nav) { return 0; };

//     int iontec(gtime_t time, const nav_t *nav, const double *pos,
//                const double *azel, int opt, double *delay, double *var)
//     {
//         *delay = 0.0;
//         *var = 0.0;
//         return 0;
//     }

//     int code2bias_ix(const int sys, const int code) { return 0; }

//     int peph2pos(gtime_t time, int sat, const nav_t *nav, int opt,
//                  double *rs, double *dts, double *var) { return 0; }
// }

#include <jni.h>
#include <android/log.h>
#include <cstring>
#include <cmath>
#include <limits>
#include <mutex>

extern "C"
{
#include "rtklib/rtklib.h"
}

#include "rtklib/CombinedAngleKalmanFilter.hpp"

#define LOG_TAG "RTKLIB_BRIDGE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// Global RTK server instance.
static rtksvr_t svr;

static CombinedAngleKalmanFilter g_kalmanFilter;
static std::mutex g_kalmanMutex;

// getSolution() is called by Kotlin every second, but RTKLIB may still hold the same solution time.
// The Kalman filter must process only NEW RTK solutions, otherwise repeated polling creates fake dt / zero-distance rejections.
static FilterOutput g_lastFilteredOutput;
static double g_lastProcessedSolutionTime = std::numeric_limits<double>::quiet_NaN();
static bool g_hasLastFilteredOutput = false;

static double solutionTimeToContinuousGpsSeconds(const gtime_t &t)
{
    int week = 0;
    const double tow = time2gpst(t, &week);
    return static_cast<double>(week) * 604800.0 + tow;
}

static int kalmanModeToInt(KalmanMode mode)
{
    switch (mode)
    {
    case KalmanMode::Update:
        return 1;
    case KalmanMode::Prediction:
        return 2;
    case KalmanMode::NotInitialized:
    default:
        return 0;
    }
}

static void clearKalmanOutputCacheLocked()
{
    g_lastFilteredOutput = FilterOutput{};
    g_lastProcessedSolutionTime = std::numeric_limits<double>::quiet_NaN();
    g_hasLastFilteredOutput = false;
}

static bool isNewSolutionTime(double t)
{
    if (!std::isfinite(t))
        return false;
    if (!g_hasLastFilteredOutput || !std::isfinite(g_lastProcessedSolutionTime))
        return true;
    return t > g_lastProcessedSolutionTime + 1e-6;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_benapp_rtk_RtkEngine_startRtkServer(
    JNIEnv *env,
    jobject /* thiz */,
    jstring geoid_path_j,
    jstring trace_path_j)
{
    const char *trace_path = env->GetStringUTFChars(trace_path_j, nullptr);
    if (trace_path != nullptr)
    {
        if (std::strlen(trace_path) > 0)
        {
            traceopen(trace_path);
            tracelevel(3);
            LOGI("Tracing started at: %s", trace_path);
        }
        env->ReleaseStringUTFChars(trace_path_j, trace_path);
    }

    // RTKLIB's standard rtksvrinit() returns void, so do not wrap it in if (!rtksvrinit(...)).
    rtksvrinit(&svr);

    {
        std::lock_guard<std::mutex> lock(g_kalmanMutex);
        g_kalmanFilter.reset();
        clearKalmanOutputCacheLocked();
    }

    prcopt_t prcopt = prcopt_default;
    prcopt.mode = PMODE_SINGLE;
    prcopt.sateph = EPHOPT_BRDC;
    prcopt.navsys = SYS_GPS | SYS_GLO | SYS_GAL | SYS_CMP | SYS_SBS;
    prcopt.nf = 3;
    prcopt.sbascorr = 0;
    prcopt.elmin = 15.0 * D2R;
    prcopt.tidecorr = 0;
    prcopt.ionoopt = IONOOPT_BRDC;
    prcopt.tropopt = TROPOPT_SAAS;
    prcopt.codesmooth = 1;

    const char *geoid_path = env->GetStringUTFChars(geoid_path_j, nullptr);
    if (geoid_path != nullptr)
    {
        if (std::strlen(geoid_path) > 0)
        {
            LOGI("Loading Geoid file from: %s", geoid_path);
            opengeoid(GEOID_EGM96_M150, geoid_path);
        }
        else
        {
            LOGE("Geoid path is empty; altitudes will be ellipsoidal.");
        }
        env->ReleaseStringUTFChars(geoid_path_j, geoid_path);
    }

    int strs[8] = {0};
    int formats[3] = {0};
    const char *paths[8] = {"", "", "", "", "", "", "", ""};
    const char *cmds[3] = {nullptr, nullptr, nullptr};
    const char *cmds_periodic[3] = {nullptr, nullptr, nullptr};
    const char *rcvopts[3] = {"", "", ""};

    strs[0] = STR_MEMBUF; // Rover input from Kotlin.
    formats[0] = STRFMT_UBX;

    strs[1] = STR_MEMBUF; // Base/NTRIP input from Kotlin.
    formats[1] = STRFMT_RTCM3;

    solopt_t solopt[2] = {solopt_default, solopt_default};
    solopt[0].posf = SOLF_LLH;
    solopt[0].height = 1; // MSL height when geoid is available.

    char errmsg[2048] = "";
    double nmeapos[3] = {0.0, 0.0, 0.0};

    if (!rtksvrstart(
            &svr, 100, 32768, strs, paths,
            formats,
            2,
            cmds,
            cmds_periodic,
            rcvopts,
            0,
            0,
            nmeapos,
            &prcopt,
            solopt,
            nullptr,
            errmsg))
    {
        LOGE("Failed to start RTK server: %s", errmsg);
        return JNI_FALSE;
    }

    LOGI("RTK Server started successfully");
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_feedRoverData(JNIEnv *env, jobject /* thiz */, jbyteArray data)
{
    if (data == nullptr)
        return;
    const jsize len = env->GetArrayLength(data);
    jbyte *c_data = env->GetByteArrayElements(data, nullptr);
    if (c_data == nullptr)
        return;

    strwrite(&svr.stream[0], reinterpret_cast<unsigned char *>(c_data), len);
    env->ReleaseByteArrayElements(data, c_data, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_feedBaseData(JNIEnv *env, jobject /* thiz */, jbyteArray data)
{
    if (data == nullptr)
        return;
    const jsize len = env->GetArrayLength(data);
    jbyte *c_data = env->GetByteArrayElements(data, nullptr);
    if (c_data == nullptr)
        return;

    strwrite(&svr.stream[1], reinterpret_cast<unsigned char *>(c_data), len);
    env->ReleaseByteArrayElements(data, c_data, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_resetKalmanFilter(JNIEnv * /* env */, jobject /* thiz */)
{
    std::lock_guard<std::mutex> lock(g_kalmanMutex);
    g_kalmanFilter.reset();
    clearKalmanOutputCacheLocked();
    LOGI("Kalman filter reset");
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_setKalmanReferenceEcef(
    JNIEnv * /* env */,
    jobject /* thiz */,
    jdouble x,
    jdouble y,
    jdouble z,
    jdouble radiusM)
{
    std::lock_guard<std::mutex> lock(g_kalmanMutex);
    g_kalmanFilter.setReferencePointEcef(x, y, z, radiusM);
    clearKalmanOutputCacheLocked();
    LOGI("Kalman reference ECEF set: x=%.3f y=%.3f z=%.3f radius=%.1f", x, y, z, radiusM);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_setKalmanReferenceLocation(
    JNIEnv * /* env */,
    jobject /* thiz */,
    jdouble latitudeDeg,
    jdouble longitudeDeg,
    jdouble altitudeM,
    jdouble radiusM)
{
    std::lock_guard<std::mutex> lock(g_kalmanMutex);
    g_kalmanFilter.setReferencePointGeodetic(latitudeDeg, longitudeDeg, altitudeM, radiusM);
    clearKalmanOutputCacheLocked();
    LOGI("Kalman reference location set: lat=%.8f lon=%.8f alt=%.2f radius=%.1f",
         latitudeDeg, longitudeDeg, altitudeM, radiusM);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_disableKalmanReferencePoint(JNIEnv * /* env */, jobject /* thiz */)
{
    std::lock_guard<std::mutex> lock(g_kalmanMutex);
    g_kalmanFilter.disableReferencePoint();
    clearKalmanOutputCacheLocked();
    LOGI("Kalman reference point disabled");
}

extern "C" JNIEXPORT jdoubleArray JNICALL
Java_com_example_benapp_rtk_RtkEngine_getSolution(JNIEnv *env, jobject /* thiz */)
{
    // [0] filtered lat, [1] filtered lon, [2] filtered hMSL,
    // [3] sol.stat, [4] ns, [5] ratio,
    // [6] cluster 0/-1, [7] kalmanMode 0/1/2,
    // [8] raw lat, [9] raw lon, [10] raw hMSL
    jdoubleArray result = env->NewDoubleArray(11);
    jdouble out[11] = {0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 0.0, 0.0, 0.0};

    sol_t solCopy{};
    bool hasSolution = false;

    rtksvrlock(&svr);
    if (svr.rtk.sol.stat != SOLQ_NONE)
    {
        solCopy = svr.rtk.sol;
        hasSolution = true;
    }
    rtksvrunlock(&svr);

    if (hasSolution)
    {
        double rawPos[3];
        ecef2pos(solCopy.rr, rawPos);

        out[8] = rawPos[0] * R2D;
        out[9] = rawPos[1] * R2D;
        out[10] = rawPos[2] - geoidh(rawPos);

        RtkEcefPoint p;
        p.x = solCopy.rr[0];
        p.y = solCopy.rr[1];
        p.z = solCopy.rr[2];
        p.vx = solCopy.rr[3];
        p.vy = solCopy.rr[4];
        p.vz = solCopy.rr[5];
        p.timeSeconds = solutionTimeToContinuousGpsSeconds(solCopy.time);

        FilterOutput filtered;
        {
            std::lock_guard<std::mutex> lock(g_kalmanMutex);
            if (isNewSolutionTime(p.timeSeconds))
            {
                filtered = g_kalmanFilter.process(p);
                g_lastFilteredOutput = filtered;
                g_lastProcessedSolutionTime = p.timeSeconds;
                g_hasLastFilteredOutput = true;
            }
            else
            {
                filtered = g_lastFilteredOutput;
            }
        }

        double ecefForOutput[3] = {solCopy.rr[0], solCopy.rr[1], solCopy.rr[2]};
        if (std::isfinite(filtered.kalmanX) &&
            std::isfinite(filtered.kalmanY) &&
            std::isfinite(filtered.kalmanZ))
        {
            ecefForOutput[0] = filtered.kalmanX;
            ecefForOutput[1] = filtered.kalmanY;
            ecefForOutput[2] = filtered.kalmanZ;
        }

        double filteredPos[3];
        ecef2pos(ecefForOutput, filteredPos);

        out[0] = filteredPos[0] * R2D;
        out[1] = filteredPos[1] * R2D;
        out[2] = filteredPos[2] - geoidh(filteredPos);
        out[3] = static_cast<double>(solCopy.stat);
        out[4] = static_cast<double>(solCopy.ns);
        out[5] = static_cast<double>(solCopy.ratio);
        out[6] = static_cast<double>(filtered.dbscanCluster);
        out[7] = static_cast<double>(kalmanModeToInt(filtered.kalmanMode));
    }

    env->SetDoubleArrayRegion(result, 0, 11, out);
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_stopRtkServer(JNIEnv * /* env */, jobject /* thiz */)
{
    const char *cmds[3] = {nullptr, nullptr, nullptr};
    rtksvrstop(&svr, cmds);
    traceclose();

    {
        std::lock_guard<std::mutex> lock(g_kalmanMutex);
        g_kalmanFilter.reset();
        clearKalmanOutputCacheLocked();
    }

    LOGI("RTK Server stopped");
}

extern "C"
{
    // Satisfies rtkpos.c without needing ppp.c
    int pppoutstat(rtk_t * /* rtk */, char * /* s */) { return 0; }

    // Satisfies rtkpos.c if it asks for precise ephemeris (not needed for standard RTK)
    int readpreceph(const char * /* f */, prcopt_t * /* p */, nav_t * /* n */) { return 0; }

    int pppnx(const prcopt_t * /* opt */) { return 0; }

    void pppos(rtk_t * /* rtk */, const obsd_t * /* obs */, int /* n */, const nav_t * /* nav */) {}

    void tidedisp(gtime_t /* tutc */, const double * /* rr */, int /* opt */, const erp_t * /* erp */,
                  const double /* odisp */[2][11][3], double *dr)
    {
        for (int i = 0; i < 3; i++)
            dr[i] = 0.0;
    }

    void satantoff(gtime_t /* time */, const double * /* rs */, int /* sat */, const nav_t * /* nav */,
                   double * /* dant */) {}

    void readsp3(const char * /* file */, nav_t * /* nav */, int /* opt */) {}

    int readrnxc(const char * /* file */, nav_t * /* nav */) { return 0; }

    int iontec(gtime_t /* time */, const nav_t * /* nav */, const double * /* pos */,
               const double * /* azel */, int /* opt */, double *delay, double *var)
    {
        *delay = 0.0;
        *var = 0.0;
        return 0;
    }

    int code2bias_ix(const int /* sys */, const int /* code */) { return 0; }

    int peph2pos(gtime_t /* time */, int /* sat */, const nav_t * /* nav */, int /* opt */,
                 double * /* rs */, double * /* dts */, double * /* var */) { return 0; }
}
