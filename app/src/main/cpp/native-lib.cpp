#include <jni.h>
#include <string>
#include <vector>
#include <fstream>
#include <android/log.h>

// Mandatory NDK workaround for hardware interference constants
namespace std {
    static constexpr size_t hardware_destructive_interference_size = 64;
    static constexpr size_t hardware_constructive_interference_size = 64;
}

#include <torch/script.h>
#include <torch/csrc/jit/mobile/module.h>
#include <torch/csrc/jit/mobile/import.h>

#define LOG_TAG "MindHandNDK"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

static torch::jit::mobile::Module module;
static std::vector<std::string> vocab;

extern "C" {

// UPDATED NAME: Matches com.example.mindhand
JNIEXPORT jboolean JNICALL
Java_com_example_mindhand_MainActivity_loadModel(
        JNIEnv *env, jobject thiz, jstring model_path, jstring vocab_path) {
    try {
        const char* m_path = env->GetStringUTFChars(model_path, nullptr);
        module = torch::jit::_load_for_mobile(std::string(m_path));
        env->ReleaseStringUTFChars(model_path, m_path);

        const char* v_path = env->GetStringUTFChars(vocab_path, nullptr);
        std::ifstream file(v_path);
        vocab.clear();
        if (file.is_open()) {
            std::string line;
            while (std::getline(file, line)) {
                if (!line.empty() && line.back() == '\r') line.pop_back();
                vocab.push_back(line);
            }
            file.close();
        }
        env->ReleaseStringUTFChars(vocab_path, v_path);
        LOGI("MindHand: Real Model and Vocab (%lu) Loaded.", vocab.size());
        return JNI_TRUE;
    } catch (const std::exception& e) {
        LOGI("MindHand Load Error: %s", e.what());
        return JNI_FALSE;
    }
}

// UPDATED NAME: Matches com.example.mindhand
JNIEXPORT jstring JNICALL
Java_com_example_mindhand_MainActivity_recognizeHandwritingFromNative(
        JNIEnv *env, jobject thiz, jfloatArray pixel_data) {

    jfloat* pixels = env->GetFloatArrayElements(pixel_data, nullptr);
    if (pixels == nullptr) return env->NewStringUTF("Error: Pixels Null");

    try {
        // 1. Load Tensor [1, 3, 64, 256]
        at::Tensor tensor = torch::from_blob(pixels, {1, 3, 64, 256}, at::kFloat).clone();
        env->ReleaseFloatArrayElements(pixel_data, pixels, JNI_ABORT);

        // 2. Preprocessing: Grayscale + Dynamic Normalization
        auto r = tensor.select(1, 0).squeeze(0);
        auto g = tensor.select(1, 1).squeeze(0);
        auto b = tensor.select(1, 2).squeeze(0);
        at::Tensor gray = (r + g + b) / 3.0f;

        // Dynamic Normalization to assist with varying lighting
        float min_v = gray.min().item<float>();
        float max_v = gray.max().item<float>();
        if (max_v > min_v) {
            gray = (gray - min_v) / (max_v - min_v);
        }

        // Apply back to 3 channels for the ResNet backbone
        tensor[0][0] = gray;
        tensor[0][1] = gray;
        tensor[0][2] = gray;

        // 3. Autoregressive Inference Loop
        std::vector<int64_t> tokens = {1}; // [SOS]
        std::string result = "";

        for (int i = 0; i < 40; i++) {
            at::Tensor tgt = torch::from_blob(tokens.data(), {1, (int64_t)tokens.size()}, at::kLong).clone();

            // Forward pass
            auto output_ivalue = module.forward({tensor, tgt});
            at::Tensor logits = output_ivalue.toTensor();

            // Select the last token's logits
            int64_t next_token = logits.select(1, logits.size(1) - 1).select(0, 0).argmax(0).item<int64_t>();

            if (next_token == 2) break; // [EOS]

            if (next_token < (int64_t)vocab.size() && next_token >= 3) {
                result += vocab[next_token];
            }
            tokens.push_back(next_token);

            if (tokens.size() > 50) break; // Safety break
        }

        return env->NewStringUTF(result.empty() ? "No text detected" : result.c_str());

    } catch (const std::exception& e) {
        LOGI("MindHand Inference Error: %s", e.what());
        return env->NewStringUTF("Inference Error");
    }
}

} // extern "C"