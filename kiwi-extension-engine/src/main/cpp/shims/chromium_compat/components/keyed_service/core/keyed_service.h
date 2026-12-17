#pragma once
class KeyedService {
 public:
  virtual ~KeyedService() = default;
  virtual void Shutdown() {}
};
