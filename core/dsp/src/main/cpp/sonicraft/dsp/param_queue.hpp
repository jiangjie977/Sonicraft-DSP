/*
 * SPDX-FileCopyrightText: 2026 jiangjie
 * SPDX-License-Identifier: GPL-3.0-only
 */
#pragma once

#include <array>
#include <atomic>
#include <cstddef>

namespace sonicraft::dsp {

/** 单生产者单消费者无锁队列；容量必须为 2 的幂。 */
template <typename T, std::size_t kCapacity>
class SpscQueue {
  static_assert((kCapacity & (kCapacity - 1)) == 0, "capacity must be power of two");

 public:
  bool Push(const T& value) {
    const std::size_t head = head_.load(std::memory_order_relaxed);
    const std::size_t next = (head + 1) & kMask;
    if (next == tail_.load(std::memory_order_acquire)) {
      // 满：丢弃并计数（生产者自增，不碰 tail_，无锁语义不变）。
      // 计数由消费端读取并落省：满环静默丢弃会让"已下发"变成永久假状态。
      dropped_.fetch_add(1, std::memory_order_relaxed);
      return false;
    }
    slots_[head] = value;
    head_.store(next, std::memory_order_release);
    return true;
  }

  bool Pop(T* out) {
    const std::size_t tail = tail_.load(std::memory_order_relaxed);
    if (tail == head_.load(std::memory_order_acquire)) return false;  // 空
    *out = slots_[tail];
    tail_.store((tail + 1) & kMask, std::memory_order_release);
    return true;
  }

  bool Empty() const { return tail_.load(std::memory_order_acquire) == head_.load(std::memory_order_acquire); }

  /** 累计因满环被丢弃的命令数（只增不减，消费端读取用）。 */
  std::size_t DroppedCount() const { return dropped_.load(std::memory_order_relaxed); }

 private:
  static constexpr std::size_t kMask = kCapacity - 1;
  std::array<T, kCapacity> slots_{};
  std::atomic<std::size_t> head_{0};
  std::atomic<std::size_t> tail_{0};
  std::atomic<std::size_t> dropped_{0};
};

/** 参数命令：实时线程消费，应用到指定节点 */
struct ParamCommand {
  int node_index;
  int param_id;
  float value;
  bool is_bypass;
};

/**
 * 容量 4096（≈64KB）：一轮全量重放实测约 200 条命令，原 256 在"启动空载不消费"
 * 时第二轮回放就会溢出丢弃 → 参数永久缺失，表现为"必须手动切开关才生效"。
 * 4096 可容纳约 20 轮连续下发；消费端 DrainCommands 每块一次清空，不会持续堆积。
 *
 * 天花板：约 20 轮（4096 ÷ 每轮约 200 条命令）。
 * 超出：改为背压（Push 失败回报调用方、等一拍再发）或分帧下发；**不要继续加容量**。
 */
using ParamQueue = SpscQueue<ParamCommand, 4096>;

}  // namespace sonicraft::dsp
