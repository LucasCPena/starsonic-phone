cmake_minimum_required(VERSION 3.16)
# C: o miniz.c (o .xlsx das planilhas de contatos, que o nucleo compila mesmo no iPhone).
project(starsonic_iphone_tests C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# Os testes do C++ do app do iPhone (starsonic/iphone): o disco, o diagnostico, o motor numa thread propria e o app
# inteiro (o IPhoneApp), com o nucleo de sempre (starsonic/core e starsonic/desktop) e o motor com o baresip, contra o
# registrador falso (tests/smoke/fake_registrar.py). C++ portatil: o que roda aqui e o que o Xcode compila no iPhone.
#   cmake -S tests/iphone -B <build> -DBARESIP_PREFIX=<PREFIX do build/baresip/build-linux.sh>
#   cmake --build <build> && <build>/iphone_tests
if(NOT BARESIP_PREFIX)
  message(FATAL_ERROR "Informe -DBARESIP_PREFIX=<prefixo do baresip> (veja build/baresip/build-linux.sh)")
endif()
get_filename_component(BARESIP_PREFIX "${BARESIP_PREFIX}" ABSOLUTE)
if(NOT EXISTS ${BARESIP_PREFIX}/lib/libstarsonic-baresip.a OR
   NOT EXISTS ${BARESIP_PREFIX}/lib/starsonic-baresip-libs.txt)
  message(FATAL_ERROR "${BARESIP_PREFIX} nao tem o baresip (rode build/baresip/build-linux.sh WORKDIR PREFIX)")
endif()

set(STARSONIC_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../starsonic)

file(GLOB STARSONIC_CORE_SOURCES CONFIGURE_DEPENDS ${STARSONIC_DIR}/core/*.cpp)
file(GLOB STARSONIC_DESKTOP_SOURCES CONFIGURE_DEPENDS ${STARSONIC_DIR}/desktop/*.cpp)
file(GLOB STARSONIC_BARESIP_SOURCES CONFIGURE_DEPENDS ${STARSONIC_DIR}/phone/baresip/*.cpp)
file(GLOB STARSONIC_IPHONE_SOURCES CONFIGURE_DEPENDS ${STARSONIC_DIR}/iphone/*.cpp)
file(GLOB IPHONE_TEST_SOURCES CONFIGURE_DEPENDS ${CMAKE_CURRENT_SOURCE_DIR}/test_*.cpp)

find_package(SQLite3 REQUIRED)
find_package(Threads REQUIRED)

# O miniz como no tests/desktop/CMakeLists.txt: so o zip na memoria e sem os nomes do zlib.
add_library(miniz STATIC ${STARSONIC_DIR}/third_party/miniz/miniz.c)
target_compile_definitions(miniz PUBLIC MINIZ_NO_STDIO MINIZ_NO_ZLIB_COMPATIBLE_NAMES)

# Do starsonic/phone, so o que o motor com o baresip usa (o PJSIP fica de fora), como no phone_tests_baresip.
add_executable(iphone_tests main.cpp ${IPHONE_TEST_SOURCES}
  ${STARSONIC_CORE_SOURCES} ${STARSONIC_DESKTOP_SOURCES}
  ${STARSONIC_DIR}/phone/CallController.cpp
  ${STARSONIC_DIR}/phone/CallEngine.cpp
  ${STARSONIC_DIR}/phone/EngineEvents.cpp
  ${STARSONIC_DIR}/phone/AccountConfig.cpp
  ${STARSONIC_DIR}/phone/PushDataCheck.cpp
  ${STARSONIC_DIR}/phone/Video.cpp
  ${STARSONIC_BARESIP_SOURCES} ${STARSONIC_IPHONE_SOURCES})
target_include_directories(iphone_tests PRIVATE
  ${STARSONIC_DIR}/core
  ${STARSONIC_DIR}/desktop
  ${STARSONIC_DIR}/phone
  ${STARSONIC_DIR}/phone/baresip
  ${STARSONIC_DIR}/iphone
  ${STARSONIC_DIR}/third_party
  ${STARSONIC_DIR}/../branding
  ${CMAKE_CURRENT_SOURCE_DIR}/..
  ${BARESIP_PREFIX}/include
  ${BARESIP_PREFIX}/include/re)
target_compile_definitions(iphone_tests PRIVATE STARSONIC_REPO_DIR="${CMAKE_CURRENT_SOURCE_DIR}/../..")
target_compile_options(iphone_tests PRIVATE -Wall -Wextra)

# O baresip (com os modulos), a libre e a libg722 chamam funcoes umas das outras: entre o --start-group e o
# --end-group a ordem nao importa. As bibliotecas do sistema sao as que o build-linux.sh escreveu.
file(STRINGS ${BARESIP_PREFIX}/lib/starsonic-baresip-libs.txt BARESIP_SYSTEM_LIBS_TEXT)
separate_arguments(BARESIP_SYSTEM_LIBS UNIX_COMMAND "${BARESIP_SYSTEM_LIBS_TEXT}")
target_link_libraries(iphone_tests PRIVATE miniz SQLite::SQLite3 Threads::Threads
  -Wl,--start-group
  ${BARESIP_PREFIX}/lib/libstarsonic-baresip.a
  ${BARESIP_PREFIX}/lib/libre.a
  ${BARESIP_PREFIX}/lib/libg722.a
  -Wl,--end-group
  ${BARESIP_SYSTEM_LIBS})

enable_testing()
add_test(NAME iphone_tests COMMAND iphone_tests)
