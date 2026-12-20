cmake_minimum_required(VERSION 3.16)
project(dsat2me VERSION 0.1.0 LANGUAGES NONE)
file(READ ${CMAKE_SOURCE_DIR}/version.txt VERSION)
string(STRIP "${VERSION}" VERSION)

# DSAT2ME: automated J2ME build (MIDP 2.0 / CLDC 1.1) with CMake.
#   cmake -S . -B build-cmake
#   cmake --build build-cmake
# Produces dist/dsat2me.jar at the project root.

find_program(JAVAC javac REQUIRED)
find_program(PROGUARD proguard REQUIRED)
find_package(Python3 COMPONENTS Interpreter REQUIRED)

file(GLOB_RECURSE STUB_SOURCES toolkit/stubs/*.java)
file(GLOB_RECURSE APP_SOURCES src/*.java)
configure_file(toolkit/Version.java.in
  ${CMAKE_SOURCE_DIR}/build/generated/com/lucmsilva/dsat2me/Version.java @ONLY)
set(DSAT2ME_BASE_URL ""
  CACHE STRING "Proxy base URL embedded in the JAR (http://LAN-IP:8080/tiles/); empty asks for the IP on the phone")
set(BASE_URL ${DSAT2ME_BASE_URL})
configure_file(toolkit/manifest.mf
  ${CMAKE_SOURCE_DIR}/build/manifest.mf @ONLY)
list(APPEND APP_SOURCES
  ${CMAKE_SOURCE_DIR}/build/generated/com/lucmsilva/dsat2me/Version.java)

set(STUBS_DIR ${CMAKE_SOURCE_DIR}/build/stubs)
set(CLASSES_DIR ${CMAKE_SOURCE_DIR}/build/classes)
set(DIST_DIR ${CMAKE_SOURCE_DIR}/dist)

# JAVA_HOME from javac, so ProGuard uses the same JDK
get_filename_component(JAVAC_REAL ${JAVAC} REALPATH)
get_filename_component(JDK_BIN ${JAVAC_REAL} DIRECTORY)
get_filename_component(JAVA_HOME ${JDK_BIN} DIRECTORY)

add_custom_command(
  OUTPUT ${CMAKE_SOURCE_DIR}/build/.stubs-done
  COMMAND ${CMAKE_COMMAND} -E make_directory ${STUBS_DIR}
  COMMAND ${JAVAC} -source 7 -target 7 -d ${STUBS_DIR} ${STUB_SOURCES}
  COMMAND ${CMAKE_COMMAND} -E touch ${CMAKE_SOURCE_DIR}/build/.stubs-done
  DEPENDS ${STUB_SOURCES}
  COMMENT "Compiling MIDP stubs"
  VERBATIM)

add_custom_command(
  OUTPUT ${CMAKE_SOURCE_DIR}/build/.classes-done
  COMMAND ${CMAKE_COMMAND} -E make_directory ${CLASSES_DIR}
  COMMAND ${JAVAC} -source 7 -target 7 -classpath ${STUBS_DIR}
          -d ${CLASSES_DIR} ${APP_SOURCES}
  COMMAND ${CMAKE_COMMAND} -E copy_directory
          ${CMAKE_SOURCE_DIR}/res ${CLASSES_DIR}
  COMMAND ${CMAKE_COMMAND} -E touch ${CMAKE_SOURCE_DIR}/build/.classes-done
  DEPENDS ${APP_SOURCES} ${CMAKE_SOURCE_DIR}/build/.stubs-done
  COMMENT "Compiling DSAT2ME"
  VERBATIM)

add_custom_command(
  OUTPUT ${DIST_DIR}/dsat2me.jar
  COMMAND ${CMAKE_COMMAND} -E make_directory ${DIST_DIR}
          ${CMAKE_SOURCE_DIR}/build
  COMMAND ${CMAKE_COMMAND} -E env JAVA_HOME=${JAVA_HOME}
          PATH=${JDK_BIN}:$ENV{PATH}
          ${PROGUARD} @${CMAKE_SOURCE_DIR}/toolkit/proguard.cfg
  COMMAND Python3::Interpreter ${CMAKE_SOURCE_DIR}/toolkit/package.py
          ${CMAKE_SOURCE_DIR}
  COMMAND Python3::Interpreter ${CMAKE_SOURCE_DIR}/toolkit/check-cldc.py
          ${DIST_DIR}/dsat2me.jar
  DEPENDS ${CMAKE_SOURCE_DIR}/build/.classes-done
          ${CMAKE_SOURCE_DIR}/toolkit/proguard.cfg
          ${CMAKE_SOURCE_DIR}/toolkit/manifest.mf
          ${CMAKE_SOURCE_DIR}/toolkit/package.py
  COMMENT "ProGuard (shrink/optimize/preverify, no obfuscation) + JAR"
  VERBATIM)

add_custom_target(dsat2me ALL
  DEPENDS ${DIST_DIR}/dsat2me.jar)

set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS
  ${CMAKE_SOURCE_DIR}/version.txt)
