// JNI bridge between BergamotNative.kt and Mozilla's Bergamot translator.
// One BlockingService serves every model; Kotlin serialises calls with a mutex.
// All strings cross JNI as standard UTF-8 byte arrays so 4-byte emoji and rare
// Unicode characters never trip JNI's Modified UTF-8 checks.

#include <jni.h>

#include <memory>
#include <string>
#include <utility>
#include <vector>

#include "translator/parser.h"
#include "translator/response_options.h"
#include "translator/service.h"
#include "translator/translation_model.h"

namespace {

using marian::bergamot::BlockingService;
using marian::bergamot::Response;
using marian::bergamot::ResponseOptions;
using marian::bergamot::TranslationModel;

BlockingService &service() {
  static BlockingService instance{BlockingService::Config{}};
  return instance;
}

std::shared_ptr<TranslationModel> &model(jlong handle) {
  return *reinterpret_cast<std::shared_ptr<TranslationModel> *>(handle);
}

std::string fromByteArray(JNIEnv *env, jbyteArray bytes) {
  jsize length = env->GetArrayLength(bytes);
  std::string result(static_cast<size_t>(length), '\0');
  if (length > 0) {
    env->GetByteArrayRegion(bytes, 0, length, reinterpret_cast<jbyte *>(&result[0]));
  }
  return result;
}

std::vector<std::string> fromByteArrays(JNIEnv *env, jobjectArray values) {
  jsize count = env->GetArrayLength(values);
  std::vector<std::string> result;
  result.reserve(static_cast<size_t>(count));
  for (jsize i = 0; i < count; ++i) {
    auto item = static_cast<jbyteArray>(env->GetObjectArrayElement(values, i));
    result.push_back(fromByteArray(env, item));
    env->DeleteLocalRef(item);
  }
  return result;
}

jobjectArray toByteArrays(JNIEnv *env, const std::vector<Response> &responses) {
  jclass byteArrayClass = env->FindClass("[B");
  jobjectArray result = env->NewObjectArray(static_cast<jsize>(responses.size()), byteArrayClass, nullptr);
  for (size_t i = 0; i < responses.size(); ++i) {
    const std::string &text = responses[i].target.text;
    jsize length = static_cast<jsize>(text.size());
    jbyteArray bytes = env->NewByteArray(length);
    if (length > 0) {
      env->SetByteArrayRegion(bytes, 0, length, reinterpret_cast<const jbyte *>(text.data()));
    }
    env->SetObjectArrayElement(result, static_cast<jsize>(i), bytes);
    env->DeleteLocalRef(bytes);
  }
  return result;
}

void throwJava(JNIEnv *env, const char *message) {
  env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), message);
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_kienhoang_dualsubreplay_translation_BergamotNative_loadModelUtf8(JNIEnv *env, jobject, jbyteArray config) {
  try {
    auto options = marian::bergamot::parseOptionsFromString(fromByteArray(env, config));
    auto loaded = std::make_shared<TranslationModel>(options);
    return reinterpret_cast<jlong>(new std::shared_ptr<TranslationModel>(std::move(loaded)));
  } catch (const std::exception &error) {
    throwJava(env, error.what());
    return 0;
  }
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_kienhoang_dualsubreplay_translation_BergamotNative_translateUtf8(JNIEnv *env, jobject, jlong handle,
                                                                            jobjectArray texts) {
  if (handle == 0) {
    throwJava(env, "Translation model handle is closed.");
    return nullptr;
  }
  try {
    auto sources = fromByteArrays(env, texts);
    std::vector<ResponseOptions> options(sources.size());
    return toByteArrays(env, service().translateMultiple(model(handle), std::move(sources), options));
  } catch (const std::exception &error) {
    throwJava(env, error.what());
    return nullptr;
  }
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_kienhoang_dualsubreplay_translation_BergamotNative_pivotUtf8(JNIEnv *env, jobject, jlong first, jlong second,
                                                                        jobjectArray texts) {
  if (first == 0 || second == 0) {
    throwJava(env, "Translation model handle is closed.");
    return nullptr;
  }
  try {
    auto sources = fromByteArrays(env, texts);
    std::vector<ResponseOptions> options(sources.size());
    return toByteArrays(env, service().pivotMultiple(model(first), model(second), std::move(sources), options));
  } catch (const std::exception &error) {
    throwJava(env, error.what());
    return nullptr;
  }
}

extern "C" JNIEXPORT void JNICALL
Java_com_kienhoang_dualsubreplay_translation_BergamotNative_releaseModel(JNIEnv *, jobject, jlong handle) {
  if (handle != 0) {
    delete reinterpret_cast<std::shared_ptr<TranslationModel> *>(handle);
  }
}
