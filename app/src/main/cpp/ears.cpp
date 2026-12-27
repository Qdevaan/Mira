// Between the app and whisper.cpp, which writes down what is said in a piece of sound.

#include <android/log.h>
#include <atomic>
#include <jni.h>
#include <string>
#include <vector>
#include "whisper.h"

namespace {
struct Ears {
  whisper_context *context;
  std::atomic<bool> stopped{false};
  std::string language;
};

Ears *of(jlong handle) { return reinterpret_cast<Ears *>(handle); }
}  // namespace

extern "C" {

// 0 if the file isn't what it should be
JNIEXPORT jlong JNICALL Java_com_mira_player_player_Ears_open(JNIEnv *env, jobject, jstring path) {
  whisper_log_set([](ggml_log_level level, const char *text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR) __android_log_print(ANDROID_LOG_ERROR, "Mira", "ears: %s", text);
  }, nullptr);
  const char *file = env->GetStringUTFChars(path, nullptr);
  whisper_context_params how = whisper_context_default_params();
  how.use_gpu = false;
  whisper_context *context = whisper_init_from_file_with_params(file, how);
  env->ReleaseStringUTFChars(path, file);
  if (!context) return 0;
  auto *ears = new Ears();
  ears->context = context;
  return reinterpret_cast<jlong>(ears);
}

JNIEXPORT void JNICALL Java_com_mira_player_player_Ears_close(JNIEnv *, jobject, jlong handle) {
  whisper_free(of(handle)->context);
  delete of(handle);
}

// From another thread, while it listens
JNIEXPORT void JNICALL Java_com_mira_player_player_Ears_stop(JNIEnv *, jobject, jlong handle) { of(handle)->stopped = true; }

// How many lines there are, or below zero if it didn't work or was stopped. The sound is mono, with 16000 samples in a second
JNIEXPORT jint JNICALL Java_com_mira_player_player_Ears_hear(JNIEnv *env, jobject, jlong handle, jshortArray sound, jint count, jstring language, jboolean english, jint most, jint threads) {
  Ears *ears = of(handle);
  std::vector<jshort> raw(count);
  env->GetShortArrayRegion(sound, 0, count, raw.data());
  std::vector<float> samples(count);
  for (jint i = 0; i < count; i++) samples[i] = static_cast<float>(raw[i]) / 32768.0f;

  if (language) {
    const char *text = env->GetStringUTFChars(language, nullptr);
    ears->language = text;
    env->ReleaseStringUTFChars(language, text);
  } else {
    ears->language = "auto";
  }
  whisper_full_params how = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
  how.n_threads = threads;
  how.language = ears->language.c_str();
  how.translate = english;
  how.no_context = true;
  how.suppress_nst = true;
  how.print_progress = false;
  how.print_realtime = false;
  how.print_timestamps = false;
  how.print_special = false;
  if (most > 0) {
    // Lines that fit on a screen, with a time of their own
    how.token_timestamps = true;
    how.max_len = most;
    how.split_on_word = true;
  }
  how.abort_callback = [](void *data) { return static_cast<Ears *>(data)->stopped.load(); };
  how.abort_callback_user_data = ears;
  if (whisper_full(ears->context, how, samples.data(), count) != 0 || ears->stopped) return -1;
  return whisper_full_n_segments(ears->context);
}

// The language that it heard, such as "en"
JNIEXPORT jstring JNICALL Java_com_mira_player_player_Ears_language(JNIEnv *env, jobject, jlong handle) {
  const char *name = whisper_lang_str(whisper_full_lang_id(of(handle)->context));
  return name ? env->NewStringUTF(name) : nullptr;
}

// As bytes, because Java writes some letters in another way
JNIEXPORT jbyteArray JNICALL Java_com_mira_player_player_Ears_text(JNIEnv *env, jobject, jlong handle, jint line) {
  const std::string text = whisper_full_get_segment_text(of(handle)->context, line);
  jbyteArray bytes = env->NewByteArray(static_cast<jsize>(text.size()));
  if (bytes) env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte *>(text.data()));
  return bytes;
}

// In ms
JNIEXPORT jlong JNICALL Java_com_mira_player_player_Ears_from(JNIEnv *, jobject, jlong handle, jint line) { return whisper_full_get_segment_t0(of(handle)->context, line) * 10; }
JNIEXPORT jlong JNICALL Java_com_mira_player_player_Ears_to(JNIEnv *, jobject, jlong handle, jint line) { return whisper_full_get_segment_t1(of(handle)->context, line) * 10; }

}  // extern "C"
