#pragma once
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

namespace base {
class PickleIterator;

class Pickle {
 public:
  void WriteBool(bool value) { uint8_t b = value ? 1 : 0; WriteBytes(&b, 1); }
  void WriteInt(int value) { WriteBytes(&value, sizeof(value)); }
  void WriteUInt32(uint32_t value) { WriteBytes(&value, sizeof(value)); }
  void WriteString(const std::string& value) {
    WriteInt(static_cast<int>(value.size()));
    if (!value.empty()) WriteBytes(value.data(), value.size());
  }
  const std::vector<uint8_t>& data_vec() const { return buf_; }
 private:
  void WriteBytes(const void* data, size_t len) {
    const auto* p = static_cast<const uint8_t*>(data);
    buf_.insert(buf_.end(), p, p + len);
  }
  friend class PickleIterator;
  std::vector<uint8_t> buf_;
};

class PickleIterator {
 public:
  explicit PickleIterator(const Pickle& pickle) : buf_(pickle.data_vec()), pos_(0) {}
  bool ReadBool(bool* result) {
    if (pos_ + 1 > buf_.size()) return false;
    *result = (buf_[pos_++] != 0);
    return true;
  }
  bool ReadInt(int* result) {
    if (pos_ + sizeof(int) > buf_.size()) return false;
    std::memcpy(result, buf_.data() + pos_, sizeof(int));
    pos_ += sizeof(int);
    return true;
  }
  bool ReadUInt32(uint32_t* result) {
    if (pos_ + sizeof(uint32_t) > buf_.size()) return false;
    std::memcpy(result, buf_.data() + pos_, sizeof(uint32_t));
    pos_ += sizeof(uint32_t);
    return true;
  }
  bool ReadString(std::string* result) {
    int len = 0;
    if (!ReadInt(&len) || len < 0 || pos_ + static_cast<size_t>(len) > buf_.size()) return false;
    result->assign(reinterpret_cast<const char*>(buf_.data() + pos_), static_cast<size_t>(len));
    pos_ += static_cast<size_t>(len);
    return true;
  }
 private:
  const std::vector<uint8_t>& buf_;
  size_t pos_;
};
}  // namespace base
