#include <jni.h>
#include <android/log.h>
#include <cstring>

// Include the master RTKLIB header
extern "C"
{
#include "rtklib/rtklib.h"
}

#define LOG_TAG "RTKLIB_BRIDGE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// Global instance of the RTK server
rtksvr_t svr;

extern "C" JNIEXPORT jboolean

    JNICALL
    Java_com_example_benapp_rtk_RtkEngine_startRtkServer(JNIEnv *env, jobject thiz,
                                                         jstring geoid_path_j,
                                                         jstring trace_path_j)
{

    // --> ADD THIS BLOCK TO START TRACING <--
    const char *trace_path = env->GetStringUTFChars(trace_path_j, nullptr);
    if (trace_path != nullptr && strlen(trace_path) > 0)
    {
        traceopen(trace_path);
        tracelevel(3); // Set trace level (0-5, higher = more verbose)
        LOGI("Tracing started at: %s", trace_path);
        env->ReleaseStringUTFChars(trace_path_j, trace_path);
    }

    // 1. Initialize the server
    if (!rtksvrinit(&svr))
    {
        LOGE("Failed to initialize RTK server");
        return JNI_FALSE;
    }

    // 2. Configure Processing Options (prcopt_t)
    prcopt_t prcopt = prcopt_default;
    prcopt.mode = PMODE_SINGLE;                                      // Kinematic RTK mode (moving rover)
    prcopt.sateph = EPHOPT_BRDC;                                     // Use broadcast ephemeris for all constellations
    prcopt.navsys = SYS_GPS | SYS_GLO | SYS_GAL | SYS_CMP | SYS_SBS; // Enable all systems
    prcopt.nf = 3;                                                   // 3 Frequencies (L1, L2, L5)
    prcopt.sbascorr = 0;                                             // Enable SBAS corrections
    prcopt.elmin = 15.0 * D2R;                                       // 15 degree elevation mask
    prcopt.tidecorr = 0;                                             // 0 = Disable Earth Tide Correction
    prcopt.ionoopt = IONOOPT_BRDC;
    prcopt.tropopt = TROPOPT_SAAS;
    prcopt.codesmooth = 1;

    // 3. Load the Geoid File for accurate Mean Sea Level altitudes
    const char *geoid_path = env->GetStringUTFChars(geoid_path_j, nullptr);
    if (geoid_path != nullptr && strlen(geoid_path) > 0)
    {
        LOGI("Loading Geoid file from: %s", geoid_path);
        opengeoid(GEOID_EGM96_M150, geoid_path);
        env->ReleaseStringUTFChars(geoid_path_j, geoid_path);
    }
    else
    {
        LOGE("Geoid path is empty, altitudes will be ellipsoidal.");
    }

    // 4. Configure Server Stream Settings
    int strs[8] = {0};    // Stream types
    int formats[3] = {0}; // Stream formats
    const char *paths[8] = {"", "", "", "", "", "", "", ""};
    const char *cmds[3] = {nullptr, nullptr, nullptr};
    const char *cmds_periodic[3] = {nullptr, nullptr, nullptr};
    const char *rcvopts[3] = {"", "", ""};

    // Rover Input (Index 0)
    strs[0] = STR_MEMBUF;    // Push bytes from Kotlin into memory
    formats[0] = STRFMT_UBX; // Expect u-blox format from phone GNSS

    // Base Station NTRIP Input (Index 1)
    strs[1] = STR_MEMBUF;      // Push bytes from Kotlin into memory
    formats[1] = STRFMT_RTCM3; // Expect RTCM Version 3 from server

    // 5. Solution Options
    solopt_t solopt[2] = {solopt_default, solopt_default};
    solopt[0].posf = SOLF_LLH; // Output Latitude/Longitude/Height
    solopt[0].height = 1;      // 1 = Output Geodetic (MSL) height instead of Ellipsoidal

    // 6. Start the background RTK server thread
    char errmsg[2048] = "";
    double nmeapos[3] = {0};

    // Server cycle = 100ms, buffer = 32768 bytes
    if (!rtksvrstart(&svr, 100, 32768, strs, paths, formats, 2, cmds, cmds_periodic,
                     rcvopts, 0, 0, nmeapos, &prcopt, solopt, nullptr, errmsg))
    {
        LOGE("Failed to start RTK server: %s", errmsg);
        return JNI_FALSE;
    }

    LOGI("RTK Server started successfully");
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_feedRoverData(JNIEnv
                                                        *env,
                                                    jobject thiz, jbyteArray data)
{
    jsize len = env->GetArrayLength(data);
    jbyte *c_data = env->GetByteArrayElements(data, nullptr);

    // Push UBX bytes to Stream 0 (Rover)
    strwrite(&svr
                  .stream[0],
             (unsigned char *)c_data, len);

    env->ReleaseByteArrayElements(data, c_data, JNI_ABORT); // Prevent memory leak
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_feedBaseData(JNIEnv
                                                       *env,
                                                   jobject thiz, jbyteArray data)
{
    jsize len = env->GetArrayLength(data);
    jbyte *c_data = env->GetByteArrayElements(data, nullptr);

    // Push RTCM3 bytes to Stream 1 (Base/NTRIP)
    strwrite(&svr
                  .stream[1],
             (unsigned char *)c_data, len);

    env->ReleaseByteArrayElements(data, c_data, JNI_ABORT); // Prevent memory leak
}

extern "C" JNIEXPORT jdoubleArray JNICALL
Java_com_example_benapp_rtk_RtkEngine_getSolution(JNIEnv *env, jobject thiz)
{
    jdoubleArray result = env->NewDoubleArray(6);
    jdouble out[6] = {0.0, 0.0, 0.0, 0.0, 0.0, 0.0};

    rtksvrlock(&svr);

    if (svr.rtk.sol.stat != SOLQ_NONE)
    {
        double pos[3];
        // Convert ECEF X,Y,Z to Lat, Lon, Height
        ecef2pos(svr.rtk.sol.rr, pos);

        // Convert radians to degrees
        out[0] = pos[0] * R2D; // Latitude
        out[1] = pos[1] * R2D; // Longitude

        // Subtract geoid separation to get Mean Sea Level
        out[2] = pos[2] - geoidh(pos);

        out[3] = (double)svr.rtk.sol.stat;  // 1=Fix, 2=Float, 5=Single(SPP)
        out[4] = (double)svr.rtk.sol.ns;    // Number of valid satellites
        out[5] = (double)svr.rtk.sol.ratio; // AR Ratio (confidence for FIX)
    }

    rtksvrunlock(&svr);

    env->SetDoubleArrayRegion(result,
                              0, 6, out);
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_benapp_rtk_RtkEngine_stopRtkServer(JNIEnv
                                                        *env,
                                                    jobject thiz)
{
    const char *cmds[3] = {nullptr, nullptr, nullptr};
    rtksvrstop(&svr, cmds);

    traceclose();

    LOGI("RTK Server stopped");
}

// --- STUBS for clean compilation ---
extern "C"
{
    // Satisfies rtkpos.c without needing ppp.c
    int pppoutstat(rtk_t *rtk, char *s) { return 0; }

    // Satisfies rtkpos.c if it asks for precise ephemeris (not needed for standard RTK)
    int readpreceph(const char *f, prcopt_t *p, nav_t *n) { return 0; }

    int pppnx(const prcopt_t *opt) { return 0; }

    void pppos(rtk_t *rtk, const obsd_t *obs, int n, const nav_t *nav) {}

    void tidedisp(gtime_t tutc, const double *rr, int opt, const erp_t *erp,
                  const double odisp[2][11][3], double *dr)
    {
        // Do nothing. Sets displacement to zero.
        for (int i = 0; i < 3; i++)
            dr[i] = 0.0;
    }

    void satantoff(gtime_t time, const double *rs, int sat, const nav_t *nav,
                   double *dant) {}

    void readsp3(const char *file, nav_t *nav, int opt) {}

    int readrnxc(const char *file, nav_t *nav) { return 0; };

    int iontec(gtime_t time, const nav_t *nav, const double *pos,
               const double *azel, int opt, double *delay, double *var)
    {
        *delay = 0.0;
        *var = 0.0;
        return 0;
    }

    int code2bias_ix(const int sys, const int code) { return 0; }

    int peph2pos(gtime_t time, int sat, const nav_t *nav, int opt,
                 double *rs, double *dts, double *var) { return 0; }
}
