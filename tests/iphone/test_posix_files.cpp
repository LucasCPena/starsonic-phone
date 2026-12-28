// O disco do iPhone (starsonic/iphone/PosixFiles): a gravacao atomica das lojas do nucleo (contas, Recentes,
// configuracoes) numa pasta de verdade.
#include "doctest/doctest.h"

#include "PosixFiles.h"
#include "iphone_fixture.h"

using iphone_test::ReadAll;
using iphone_test::TempFolder;
using starsonic::PosixFiles;

TEST_CASE("PosixFiles writes atomically and reads back") {
    TempFolder folder;
    PosixFiles files;
    const std::string path = folder.File("contas.json");
    CHECK(files.WriteAtomic(path, "abc"));
    REQUIRE(files.Read(path).has_value());
    CHECK(*files.Read(path) == "abc");
    CHECK(files.Exists(path));
    CHECK(ReadAll(path) == "abc");
}

TEST_CASE("PosixFiles replaces an existing file and leaves no .tmp behind") {
    TempFolder folder;
    PosixFiles files;
    const std::string path = folder.File("config.json");
    REQUIRE(files.WriteAtomic(path, "primeira"));
    REQUIRE(files.WriteAtomic(path, "segunda"));
    CHECK(files.Read(path).value_or("") == "segunda");
    CHECK_FALSE(files.Exists(path + ".tmp"));
}

TEST_CASE("PosixFiles reports a missing file and a write into a missing folder as failures") {
    TempFolder folder;
    PosixFiles files;
    CHECK_FALSE(files.Read(folder.File("sem-arquivo.json")).has_value());
    CHECK_FALSE(files.Exists(folder.File("sem-arquivo.json")));
    const std::string missing = folder.File("pasta-que-nao-existe") + "/x.json";
    CHECK_FALSE(files.WriteAtomic(missing, "a"));
    CHECK_FALSE(files.Exists(missing));
    CHECK_FALSE(files.Exists(missing + ".tmp"));

    // A gravacao que falha no meio deixa o arquivo de antes: aqui o .tmp nao abre (uma pasta com o nome dele).
    const std::string path = folder.File("recentes.json");
    REQUIRE(files.WriteAtomic(path, "antes"));
    std::filesystem::create_directory(path + ".tmp");
    CHECK_FALSE(files.WriteAtomic(path, "depois"));
    CHECK(files.Read(path).value_or("") == "antes");
}

TEST_CASE("PosixFiles renames over an existing file") {
    TempFolder folder;
    PosixFiles files;
    const std::string from = folder.File("a.json");
    const std::string to = folder.File("b.json");
    REQUIRE(files.WriteAtomic(from, "de a"));
    REQUIRE(files.WriteAtomic(to, "de b"));
    CHECK(files.Rename(from, to));
    CHECK(files.Read(to).value_or("") == "de a");
    CHECK_FALSE(files.Exists(from));
    CHECK_FALSE(files.Rename(folder.File("nao-existe.json"), to));
}
