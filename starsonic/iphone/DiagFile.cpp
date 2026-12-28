#include "DiagFile.h"

#include <sys/stat.h>
#include <time.h>

#include <chrono>
#include <ctime>
#include <utility>

#include "LogRedaction.h"

namespace starsonic {

namespace {

// "AAAA-MM-DD hh:mm:ss.mmm ", na hora local.
std::string Stamp() {
    using namespace std::chrono;
    const system_clock::time_point now = system_clock::now();
    const long long ms = duration_cast<milliseconds>(now.time_since_epoch()).count() % 1000;
    const std::time_t seconds = system_clock::to_time_t(now);
    std::tm local = {};
    localtime_r(&seconds, &local);
    char text[80];   // folgado: o GCC conta o pior caso de cada %d
    std::snprintf(text, sizeof(text), "%04d-%02d-%02d %02d:%02d:%02d.%03d ", local.tm_year + 1900, local.tm_mon + 1,
                  local.tm_mday, local.tm_hour, local.tm_min, local.tm_sec, static_cast<int>(ms));
    return text;
}

// As quebras de linha viram espaco, e os espacos do fim saem (como no DiagLog.cpp do Windows).
std::string OneLine(const std::string& line) {
    std::string out = line;
    for (char& ch : out) {
        if (ch == '\r' || ch == '\n') ch = ' ';
    }
    while (!out.empty() && out.back() == ' ') out.pop_back();
    return out;
}

}  // namespace

DiagFile::DiagFile(std::string path) : path_(std::move(path)) {
    std::lock_guard<std::mutex> lock(mutex_);
    OpenLocked();
}

DiagFile::~DiagFile() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (file_) std::fclose(file_);
    file_ = nullptr;
}

void DiagFile::Write(const std::string& line) {
    // O valor do Authorization sai antes de as quebras virarem espaco (o RedactSecrets le linha por linha).
    const std::string text = Stamp() + OneLine(RedactSecrets(line)) + "\n";
    std::lock_guard<std::mutex> lock(mutex_);
    if (size_ + static_cast<long long>(text.size()) > kMaxBytes) RotateLocked();
    if (!file_) OpenLocked();
    if (!file_) return;
    const size_t written = std::fwrite(text.data(), 1, text.size(), file_);
    size_ += static_cast<long long>(written);
    std::fflush(file_);   // a linha fica no arquivo mesmo se o app morrer logo depois
}

void DiagFile::OpenLocked() {
    file_ = std::fopen(path_.c_str(), "ab");
    size_ = 0;
    if (!file_) return;
    struct stat info;
    if (::fstat(fileno(file_), &info) == 0) size_ = static_cast<long long>(info.st_size);
}

void DiagFile::RotateLocked() {
    if (file_) std::fclose(file_);
    file_ = nullptr;
    (void)std::rename(path_.c_str(), (path_ + ".1").c_str());   // troca o .1 de antes
    OpenLocked();
}

}  // namespace starsonic
