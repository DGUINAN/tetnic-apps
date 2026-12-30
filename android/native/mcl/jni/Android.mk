# tetnic wallet: ONE self-contained JNI library from UNMODIFIED herumi/mcl v4.30 (commit 9f49ba06, same source as the
# frozen server lib d129e974). Static libc++ (APP_STL c++_static); only bionic libc/libm/libdl stay dynamic (Android
# cannot load JNI code any other way). Exports ONLY JNI entry points (version script). Built by build.sh.
LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_CPP_EXTENSION := .cpp .ll .cxx
LOCAL_MODULE := mcljava
ifeq ($(TARGET_ARCH_ABI),x86_64)
  MY_BIT := 64
endif
ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
  MY_BIT := 64
endif
ifeq ($(TARGET_ARCH_ABI),armeabi-v7a)
  MY_BIT := 32
endif
ifeq ($(MY_BIT),64)
  MY_BASE_LL := $(MCL_DIR)/src/base64.ll $(MCL_DIR)/src/bint64.ll
  LOCAL_CPPFLAGS += -DMCL_SIZEOF_UNIT=8
endif
ifeq ($(MY_BIT),32)
  MY_BASE_LL := $(MCL_DIR)/src/base32.ll $(MCL_DIR)/src/bint32.ll
  LOCAL_CPPFLAGS += -DMCL_SIZEOF_UNIT=4
endif
LOCAL_SRC_FILES := $(MCL_DIR)/ffi/java/mcl_wrap.cxx $(MCL_DIR)/src/bn_c384_256.cpp $(MCL_DIR)/src/fp.cpp $(MY_BASE_LL)
LOCAL_C_INCLUDES := $(MCL_DIR)/include $(MCL_DIR)/src $(MCL_DIR)/ffi/java
LOCAL_CPPFLAGS += -DMCL_DONT_USE_XBYAK -O3 -DNDEBUG -fPIC -DMCL_USE_LLVM=1 -DMCL_FP_BIT=384 -DMCL_FR_BIT=256 -DMCL_BINT_ASM=1 -DMCL_BINT_ASM_X64=0 -DMCL_MSM=0
LOCAL_CPPFLAGS += -fno-threadsafe-statics -fvisibility=hidden -fvisibility-inlines-hidden -ffunction-sections -fdata-sections
LOCAL_LDFLAGS += -Wl,--version-script=$(LOCAL_PATH)/exports.map -Wl,--gc-sections -Wl,-z,max-page-size=16384 -Wl,--build-id=sha1
include $(BUILD_SHARED_LIBRARY)
