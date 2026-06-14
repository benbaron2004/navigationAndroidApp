
# For more information about using CMake with Android Studio, read the
# documentation: https://d.android.com/studio/projects/add-native-code.html.
# For more examples on how to use CMake, see https://github.com/android/ndk-samples.

# Sets the minimum CMake version required for this project.
cmake_minimum_required(VERSION 3.22.1)

# Declares the project name. The project name can be accessed via ${ PROJECT_NAME},
# Since this is the top level CMakeLists.txt, the project name is also accessible
# with ${CMAKE_PROJECT_NAME} (both CMake variables are in-sync within the top level
# build script scope).
project("rtklib_bridge")

# ---------------------------------------------------------
# RTKLIB Compiler Flags
# These turn on the specific satellite systems and features.
# ---------------------------------------------------------
add_definitions(
        -DENAGLO   # Enable GLONASS
        -DENAGAL   # Enable Galileo
        -DENACMP   # Enable BeiDou
        -DNFREQ=3  # Support 3 frequencies (L1, L2, L5)
        -DTRACE    # Enable RTKLIB internal tracing/debugging
)

# Tell CMake where to find the header files (rtklib.h)
include_directories(rtklib)

# ---------------------------------------------------------
# Create the Native Library
# ---------------------------------------------------------
# SHARED means it builds a .so (Shared Object) file that Android can load
add_library(rtklib_bridge SHARED
        # 1. Your custom JNI Bridge (we will write this next)
        rtklib_bridge.cpp
        rtklib/CombinedAngleKalmanFilter.cpp

        # 2. RTKLIB Core Math & Logic
        rtklib/rtkcmn.c
        rtklib/rtkpos.c
        rtklib/rtksvr.c
        rtklib/pntpos.c
        rtklib/ephemeris.c
        rtklib/lambda.c
        rtklib/solution.c
        rtklib/geoid.c
        rtklib/sbas.c
        rtklib/trace.c

        # 3. RTKLIB Parsers & Streams
        rtklib/rtcm.c
        rtklib/rtcm2.c
        rtklib/rtcm3.c
        rtklib/rtcm3e.c
        rtklib/rcvraw.c
        rtklib/stream.c
        rtklib/rcv/ublox.c
        rtklib/rcv/rt17.c
        rtklib/rcv/binex.c
        rtklib/rcv/crescent.c
        rtklib/rcv/javad.c
        rtklib/rcv/novatel.c
        rtklib/rcv/nvs.c
        rtklib/rcv/septentrio.c
        rtklib/rcv/skytraq.c
        rtklib/rcv/swiftnav.c
        rtklib/rcv/unicore.c


)
# Creates and names a library, sets it as either STATIC
# or SHARED, and provides the relative paths to its source code.
# You can define multiple libraries, and CMake builds them for you.
# Gradle automatically packages shared libraries with your APK.
#
# In this top level CMakeLists.txt, ${CMAKE_PROJECT_NAME} is used to define
# the target library name; in the sub-module's CMakeLists.txt, ${PROJECT_NAME}
# is preferred for the same purpose.
#
# In order to load a library into your app from Java/Kotlin, you must call
# System.loadLibrary() and pass the name of the library defined here;
# for GameActivity/NativeActivity derived applications, the same library name must be
# used in the AndroidManifest.xml file.

# Find Android's built-in logging library (so our Logcat modifications work)
find_library(log-lib log)
# Specifies libraries CMake should link to your target library. You
# can link libraries from various origins, such as libraries defined in this
# build script, prebuilt third-party libraries, or Android system libraries.
target_link_libraries(rtklib_bridge ${log-lib})
# List libraries link to the target library
