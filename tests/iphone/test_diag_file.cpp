// O diagnostico do iPhone (starsonic/iphone/DiagFile): o diagnostico.log com o formato do Windows (DiagLog.cpp): a
// data e a hora locais com milissegundos, uma linha por linha, sem os valores do Authorization, e o .1 depois de 1 MB.
#include "doctest/doctest.h"

#include <regex>
#include <sstream>
#include <thread>
#include <vector>

#include "DiagFile.h"
#include "iphone_fixture.h"

using iphone_test::ReadAll;
using iphone_test::TempFolder;
using starsonic::DiagFile;

namespace {

const std::regex kStamp(R"(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3} .*)");

std::vector<std::string> Lines(const std::string& text) {
    std::vector<std::string> lines;
    std::istringstream in(text);
    std::string line;
    while (std::getline(in, line)) lines.push_back(line);
    return lines;
}

}  // namespace

TEST_CASE("DiagFile stamps each line with the local date and time to the millisecond") {
    TempFolder folder;
    DiagFile diag(folder.File("diagnostico.log"));
    CHECK(diag.Path() == folder.File("diagnostico.log"));
    diag.Write("abrindo");
    const std::string text = ReadAll(folder.File("diagnostico.log"));
    CHECK(std::regex_match(text, std::regex(R"(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3} abrindo\n)")));
}

TEST_CASE("DiagFile turns line breaks into spaces and removes the Authorization values") {
    TempFolder folder;
    DiagFile diag(folder.File("diagnostico.log"));
    diag.Write("REGISTER sip:x\r\nAuthorization: Digest username=\"2001\", response=\"abc123\"\r\n");
    const std::string text = ReadAll(folder.File("diagnostico.log"));
    const std::vector<std::string> lines = Lines(text);
    REQUIRE(lines.size() == 1);
    CHECK(text.find("abc123") == std::string::npos);
    CHECK(text.find("Authorization: <oculto>") != std::string::npos);
    CHECK(text.find("REGISTER sip:x") != std::string::npos);
}

TEST_CASE("DiagFile rotates past 1 MB into diagnostico.log.1, replacing the old one") {
    TempFolder folder;
    const std::string path = folder.File("diagnostico.log");
    {
        std::ofstream old(path + ".1", std::ios::binary);
        old << "velho\n";
    }
    DiagFile diag(path);
    const std::string line(1000, 'x');
    for (int i = 0; i < 1100; ++i) diag.Write(line);   // uns 1,1 MB com os carimbos
    const std::string rotated = ReadAll(path + ".1");
    CHECK_FALSE(rotated.empty());
    CHECK(rotated.find("velho") == std::string::npos);
    CHECK(static_cast<long long>(ReadAll(path).size()) < DiagFile::kMaxBytes);
    CHECK(static_cast<long long>(rotated.size()) <= DiagFile::kMaxBytes);
}

TEST_CASE("DiagFile writes from many threads without mixing lines") {
    TempFolder folder;
    DiagFile diag(folder.File("diagnostico.log"));
    std::vector<std::thread> threads;
    for (int t = 0; t < 4; ++t) {
        threads.emplace_back([&diag, t] {
            for (int i = 0; i < 500; ++i) diag.Write("thread " + std::to_string(t) + " linha " + std::to_string(i));
        });
    }
    for (std::thread& thread : threads) thread.join();
    const std::vector<std::string> lines = Lines(ReadAll(folder.File("diagnostico.log")));
    CHECK(lines.size() == 2000);
    int good = 0;
    for (const std::string& line : lines) {
        if (std::regex_match(line, std::regex(R"(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3} thread [0-3] linha \d+)"))) ++good;
    }
    CHECK(good == 2000);
}
