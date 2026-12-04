// SPDX-FileCopyrightText: Copyright 2026 shadPS4 Emulator Project
// SPDX-License-Identifier: GPL-2.0-or-later

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstdlib>
#include <memory>
#include <optional>
#include <span>
#include <thread>
#ifdef __ANDROID__
#include <dlfcn.h>
#endif

#include "common/logging/log.h"
#include "core/emulator_settings.h"
#include "core/libraries/audio/audioout.h"
#include "core/libraries/audio/audioout_backend.h"
#include "platform/bachata/audio_transport.h"

namespace Libraries::AudioOut {
namespace {

#ifdef __ANDROID__
struct AAudioStreamBuilder;
struct AAudioStream;

class AAudioFallback {
public:
    AAudioFallback() = default;
    ~AAudioFallback() {
        Close();
    }

    bool Open(std::uint32_t sample_rate) {
        lib = dlopen("libaaudio.so", RTLD_NOW);
        if (!lib) {
            return false;
        }
        auto create_builder = reinterpret_cast<int32_t (*)(AAudioStreamBuilder**)>(
            dlsym(lib, "AAudio_createStreamBuilder"));
        auto set_dir = reinterpret_cast<void (*)(AAudioStreamBuilder*, int32_t)>(
            dlsym(lib, "AAudioStreamBuilder_setDirection"));
        auto set_sharing = reinterpret_cast<void (*)(AAudioStreamBuilder*, int32_t)>(
            dlsym(lib, "AAudioStreamBuilder_setSharingMode"));
        auto set_perf = reinterpret_cast<void (*)(AAudioStreamBuilder*, int32_t)>(
            dlsym(lib, "AAudioStreamBuilder_setPerformanceMode"));
        auto set_rate = reinterpret_cast<void (*)(AAudioStreamBuilder*, int32_t)>(
            dlsym(lib, "AAudioStreamBuilder_setSampleRate"));
        auto set_ch = reinterpret_cast<void (*)(AAudioStreamBuilder*, int32_t)>(
            dlsym(lib, "AAudioStreamBuilder_setChannelCount"));
        auto set_fmt = reinterpret_cast<void (*)(AAudioStreamBuilder*, int32_t)>(
            dlsym(lib, "AAudioStreamBuilder_setFormat"));
        auto open_stream = reinterpret_cast<int32_t (*)(AAudioStreamBuilder*, AAudioStream**)>(
            dlsym(lib, "AAudioStreamBuilder_openStream"));
        auto del_builder = reinterpret_cast<int32_t (*)(AAudioStreamBuilder*)>(
            dlsym(lib, "AAudioStreamBuilder_delete"));
        auto req_start = reinterpret_cast<int32_t (*)(AAudioStream*)>(
            dlsym(lib, "AAudioStream_requestStart"));
        write_fn = reinterpret_cast<int32_t (*)(AAudioStream*, const void*, int32_t, int64_t)>(
            dlsym(lib, "AAudioStream_write"));
        stop_fn = reinterpret_cast<int32_t (*)(AAudioStream*)>(
            dlsym(lib, "AAudioStream_requestStop"));
        close_fn = reinterpret_cast<int32_t (*)(AAudioStream*)>(
            dlsym(lib, "AAudioStream_close"));

        if (!create_builder || !set_dir || !set_rate || !set_ch || !set_fmt || !open_stream ||
            !del_builder || !req_start || !write_fn || !stop_fn || !close_fn) {
            Close();
            return false;
        }

        AAudioStreamBuilder* builder = nullptr;
        if (create_builder(&builder) != 0 || !builder) {
            Close();
            return false;
        }
        set_dir(builder, 0); // AAUDIO_DIRECTION_OUTPUT
        if (set_sharing) {
            set_sharing(builder, 1); // AAUDIO_SHARING_MODE_SHARED
        }
        if (set_perf) {
            set_perf(builder, 12); // AAUDIO_PERFORMANCE_MODE_LOW_LATENCY
        }
        set_rate(builder, static_cast<int32_t>(sample_rate));
        set_ch(builder, 2);
        set_fmt(builder, 1); // AAUDIO_FORMAT_PCM_I16

        const int32_t open_res = open_stream(builder, &stream);
        del_builder(builder);
        if (open_res != 0 || !stream) {
            Close();
            return false;
        }
        if (req_start(stream) != 0) {
            Close();
            return false;
        }
        return true;
    }

    bool Write(const std::int16_t* data, std::uint32_t frames) {
        if (!stream || !write_fn) {
            return false;
        }
        return write_fn(stream, data, static_cast<int32_t>(frames), 100000000LL) >= 0;
    }

    void Close() {
        if (stream) {
            if (stop_fn) {
                stop_fn(stream);
            }
            if (close_fn) {
                close_fn(stream);
            }
            stream = nullptr;
        }
        if (lib) {
            dlclose(lib);
            lib = nullptr;
        }
        write_fn = nullptr;
        stop_fn = nullptr;
        close_fn = nullptr;
    }

    bool IsOpen() const {
        return stream != nullptr;
    }

private:
    void* lib = nullptr;
    AAudioStream* stream = nullptr;
    int32_t (*write_fn)(AAudioStream*, const void*, int32_t, int64_t) = nullptr;
    int32_t (*stop_fn)(AAudioStream*) = nullptr;
    int32_t (*close_fn)(AAudioStream*) = nullptr;
};
#endif

class BachataPortBackend final : public PortBackend {
public:
    explicit BachataPortBackend(const PortOut& port)
        : buffer_frames(port.buffer_frames), sample_rate(port.sample_rate),
          channels(port.format_info.num_channels), is_float(port.format_info.is_float) {
        const char* socket_path = std::getenv("BACHATA_ALSA_SOCKET");
        if (socket_path != nullptr && socket_path[0] == /) {
            transport = Platform::Bachata::AudioTransport::Connect(socket_path);
            const std::uint32_t output_size = buffer_frames * 2 * sizeof(std::int16_t);
            if (!transport || !transport->Prepare(2, Platform::Bachata::AudioSampleType::S16LittleEndian,
                                                  sample_rate, output_size)) {
                transport.reset();
                LOG_ERROR(Lib_AudioOut, "Failed to connect Bachata audio transport");
            } else {
                LOG_INFO(Lib_AudioOut, "Opened Bachata audio transport ({} Hz, {} input channels)",
                         sample_rate, channels);
                return;
            }
        }
#ifdef __ANDROID__
        if (sample_rate != 0 && aaudio.Open(sample_rate)) {
            LOG_INFO(Lib_AudioOut, "Opened Android AAudio output ({} Hz, {} input channels)",
                     sample_rate, channels);
            return;
        }
        LOG_ERROR(Lib_AudioOut, "Failed to open Android AAudio output; falling back to silent pacing");
#else
        LOG_ERROR(Lib_AudioOut, "BACHATA_ALSA_SOCKET is unavailable");
#endif
    }

    void Output(void* source) override {
        const bool has_aaudio =
#ifdef __ANDROID__
            aaudio.IsOpen();
#else
            false;
#endif
        if (!transport && !has_aaudio && sample_rate != 0) {
            static std::atomic<std::uint32_t> silent_calls{0};
            if (silent_calls.fetch_add(1) % 500 == 0) {
                LOG_INFO(Lib_AudioOut, "Bachata audio has no transport; pacing silent output");
            }
            std::this_thread::sleep_for(
                std::chrono::microseconds(1000000ULL * buffer_frames / sample_rate));
            return;
        }
        if (source == nullptr) {
            return;
        }
        const float global_gain = EmulatorSettings.GetVolumeSlider() * 0.01f;
        const auto pcm = Platform::Bachata::ConvertPcmToStereo(
            source, buffer_frames, channels, is_float,
            std::clamp(channel_gain.load(std::memory_order_relaxed) * global_gain, 0.0f, 1.0f));
        if (transport) {
            const auto bytes = std::as_bytes(std::span{pcm});
            if (!transport->Write(
                    {reinterpret_cast<const std::uint8_t*>(bytes.data()), bytes.size()})) {
                LOG_ERROR(Lib_AudioOut, "Bachata audio transport disconnected");
                transport.reset();
            }
            return;
        }
#ifdef __ANDROID__
        if (aaudio.IsOpen() && !aaudio.Write(pcm.data(), buffer_frames)) {
            LOG_ERROR(Lib_AudioOut, "Android AAudio write failed; closing stream");
            aaudio.Close();
        }
#endif
    }

    void SetVolume(const std::array<int, 8>& volumes) override {
        int maximum = 0;
        for (std::uint8_t channel = 0; channel < channels; ++channel) {
            maximum = std::max(maximum, std::abs(volumes[channel]));
        }
        channel_gain.store(std::clamp(maximum / 32768.0f, 0.0f, 1.0f),
                           std::memory_order_relaxed);
    }

private:
    std::optional<Platform::Bachata::AudioTransport> transport;
#ifdef __ANDROID__
    AAudioFallback aaudio;
#endif
    std::uint32_t buffer_frames;
    std::uint32_t sample_rate;
    std::uint8_t channels;
    bool is_float;
    std::atomic<float> channel_gain{1.0f};
};

} // namespace

std::unique_ptr<PortBackend> BachataAudioOut::Open(PortOut& port) {
    return std::make_unique<BachataPortBackend>(port);
}

} // namespace Libraries::AudioOut
