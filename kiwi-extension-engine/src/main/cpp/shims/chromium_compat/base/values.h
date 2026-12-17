#pragma once
#include "base/strings/string_piece.h"
#include "third_party/abseil-cpp/absl/types/optional.h"
#include <map>
#include <memory>
#include <string>
#include <variant>
#include <vector>

namespace base {

class Value {
 public:
  enum class Type { NONE = 0, BOOLEAN, INTEGER, DOUBLE, STRING, BINARY, DICT, LIST };

  class Dict;
  class List {
   public:
    List() = default;
    void Append(Value&& v) { items_.push_back(std::move(v)); }
    void Append(const std::string& s) { items_.emplace_back(s); }
    void Append(const char* s) { items_.emplace_back(s ? std::string(s) : std::string()); }
    void Append(int i) { items_.emplace_back(i); }
    void Append(bool b) { items_.emplace_back(b); }
    size_t size() const { return items_.size(); }
    bool empty() const { return items_.empty(); }
    const Value& operator[](size_t i) const { return items_[i]; }
    Value& operator[](size_t i) { return items_[i]; }
    auto begin() { return items_.begin(); }
    auto end() { return items_.end(); }
    auto begin() const { return items_.begin(); }
    auto end() const { return items_.end(); }
    bool operator==(const List& o) const { return items_ == o.items_; }
   private:
    std::vector<Value> items_;
  };

  class Dict {
   public:
    Dict() = default;
    void Set(StringPiece key, Value&& v) { entries_[std::string(key)] = std::move(v); }
    void Set(StringPiece key, const std::string& s) { entries_[std::string(key)] = Value(s); }
    void Set(StringPiece key, const char* s) { entries_[std::string(key)] = Value(s ? std::string(s) : std::string()); }
    void Set(StringPiece key, int i) { entries_[std::string(key)] = Value(i); }
    void Set(StringPiece key, bool b) { entries_[std::string(key)] = Value(b); }
    const Value* Find(StringPiece key) const {
      auto it = entries_.find(std::string(key));
      return it == entries_.end() ? nullptr : &it->second;
    }
    const std::string* FindString(StringPiece key) const {
      const Value* v = Find(key);
      return v ? v->GetIfString() : nullptr;
    }
    absl::optional<bool> FindBool(StringPiece key) const {
      const Value* v = Find(key);
      return v ? v->GetIfBool() : absl::nullopt;
    }
    absl::optional<int> FindInt(StringPiece key) const {
      const Value* v = Find(key);
      return v ? v->GetIfInt() : absl::nullopt;
    }
    const List* FindList(StringPiece key) const {
      const Value* v = Find(key);
      return v ? v->GetIfList() : nullptr;
    }
    const Dict* FindDict(StringPiece key) const {
      const Value* v = Find(key);
      return v ? v->GetIfDict() : nullptr;
    }
    bool contains(StringPiece key) const { return entries_.count(std::string(key)) > 0; }
    bool empty() const { return entries_.empty(); }
    size_t size() const { return entries_.size(); }
    auto begin() const { return entries_.begin(); }
    auto end() const { return entries_.end(); }
    bool operator==(const Dict& o) const { return entries_ == o.entries_; }
   private:
    std::map<std::string, Value> entries_;
  };

  Value() : data_(std::monostate{}) {}
  explicit Value(Type t) {
    switch (t) {
      case Type::BOOLEAN: data_ = false; break;
      case Type::INTEGER: data_ = 0; break;
      case Type::DOUBLE: data_ = 0.0; break;
      case Type::STRING: data_ = std::string(); break;
      case Type::DICT: data_ = Dict(); break;
      case Type::LIST: data_ = List(); break;
      default: data_ = std::monostate{}; break;
    }
  }
  explicit Value(bool b) : data_(b) {}
  explicit Value(int i) : data_(i) {}
  explicit Value(double d) : data_(d) {}
  explicit Value(const char* s) : data_(std::string(s ? s : "")) {}
  explicit Value(std::string s) : data_(std::move(s)) {}
  explicit Value(StringPiece s) : data_(std::string(s)) {}
  explicit Value(Dict d) : data_(std::move(d)) {}
  explicit Value(List l) : data_(std::move(l)) {}

  bool is_none() const { return std::holds_alternative<std::monostate>(data_); }
  bool is_bool() const { return std::holds_alternative<bool>(data_); }
  bool is_int() const { return std::holds_alternative<int>(data_); }
  bool is_double() const { return std::holds_alternative<double>(data_); }
  bool is_string() const { return std::holds_alternative<std::string>(data_); }
  bool is_dict() const { return std::holds_alternative<Dict>(data_); }
  bool is_list() const { return std::holds_alternative<List>(data_); }

  const std::string& GetString() const { return std::get<std::string>(data_); }
  bool GetBool() const { return std::get<bool>(data_); }
  int GetInt() const { return std::get<int>(data_); }
  const List& GetList() const { return std::get<List>(data_); }
  const Dict& GetDict() const { return std::get<Dict>(data_); }

  const std::string* GetIfString() const { return std::get_if<std::string>(&data_); }
  absl::optional<bool> GetIfBool() const {
    if (auto* p = std::get_if<bool>(&data_)) return *p;
    return absl::nullopt;
  }
  absl::optional<int> GetIfInt() const {
    if (auto* p = std::get_if<int>(&data_)) return *p;
    return absl::nullopt;
  }
  const List* GetIfList() const { return std::get_if<List>(&data_); }
  const Dict* GetIfDict() const { return std::get_if<Dict>(&data_); }
  List* GetIfList() { return std::get_if<List>(&data_); }
  Dict* GetIfDict() { return std::get_if<Dict>(&data_); }

  Value Clone() const { return *this; }
  bool operator==(const Value& o) const { return data_ == o.data_; }

 protected:
  std::variant<std::monostate, bool, int, double, std::string, Dict, List> data_;
};

class ListValue : public Value {
 public:
  ListValue() : Value(Type::LIST) {}
  void Append(Value&& v) { GetIfList()->Append(std::move(v)); }
  void Append(std::unique_ptr<Value> v) { if (v) GetIfList()->Append(std::move(*v)); }
  void AppendString(const std::string& s) { GetIfList()->Append(s); }
  bool empty() const { return GetList().empty(); }
  size_t size() const { return GetList().size(); }
};

class DictionaryValue : public Value {
 public:
  DictionaryValue() : Value(Type::DICT) {}
  operator const Dict&() const { return GetDict(); }
  const std::string* FindStringKey(StringPiece key) const { return GetDict().FindString(key); }
  absl::optional<bool> FindBoolKey(StringPiece key) const { return GetDict().FindBool(key); }
  absl::optional<int> FindIntKey(StringPiece key) const { return GetDict().FindInt(key); }
  const Value* FindKey(StringPiece key) const { return GetDict().Find(key); }
};

using ValueView = const Value&;

}  // namespace base
