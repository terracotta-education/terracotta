import { afterEach, describe, expect, it, vi } from "vitest";

const push = vi.fn();

vi.mock("vue-router", () => ({
  useRouter: () => ({
    push
  })
}));

vi.mock("sweetalert2", () => ({
  default: {
    fire: vi.fn().mockResolvedValue({})
  }
}));

vi.mock("@/services", () => ({
  experimentService: {
    update: vi.fn()
  },
  apiService: {
    reportStep: vi.fn(),
    getStepStatus: vi.fn()
  }
}));

import { createPinia, setActivePinia } from "pinia";

import Swal from "sweetalert2";
import { experimentService, apiService } from "@/services";
import { mountComponent } from "@/test-utils/mount";
import SelectionMethod from "./SelectionMethod.vue";
import { navigation as navigationModule } from "@/store/navigation.module";
import { configuration as configurationModule } from "@/store/configuration.module";

const buildExperiment = (overrides = {}) => ({
  experimentId: 1,
  participationType: null,
  ...overrides
});

const BATCH_ID = "batch-1";

describe("SelectionMethod", () => {
  afterEach(() => {
    vi.clearAllMocks();
  });

  it("renders all three participation panels", () => {
    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    expect(wrapper.text()).toContain("Students will be invited to consent");
    expect(wrapper.text()).toContain("Teacher will manually decide");
    expect(wrapper.text()).toContain("Automatically include all students");
  });

  it("does not disable any panel when no participation type has been selected yet", () => {
    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    const panels = wrapper.findAllComponents({ name: "VExpansionPanel" });
    panels.forEach(panel => {
      expect(panel.props("disabled")).toBeFalsy();
    });
  });

  it("disables the other panels once a participation type has been selected", async () => {
    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment({ participationType: "MANUAL" }) }
    });

    await wrapper.vm.$nextTick();

    const panels = wrapper.findAllComponents({ name: "VExpansionPanel" });

    // order: CONSENT, MANUAL, AUTO
    expect(panels[0].props("disabled")).toBe(true);
    expect(panels[1].props("disabled")).toBeFalsy();
    expect(panels[2].props("disabled")).toBe(true);
  });

  it("selecting CONSENT saves the experiment, reports the step, polls until completed, and routes to the consent overview", async () => {
    vi.useFakeTimers();

    try {
      experimentService.update.mockResolvedValue({ status: 200 });
      apiService.reportStep.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });
      apiService.getStepStatus.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "COMPLETED" }
      });

      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment() }
      });

      const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
      await selectButtons[0].trigger("click");
      await flushWithFakeTimers(wrapper);

      expect(experimentService.update).toHaveBeenCalledWith(
        expect.objectContaining({ participationType: "CONSENT" })
      );
      expect(apiService.reportStep).toHaveBeenCalledWith(
        1,
        "participation_type",
        null,
        false
      );

      // not yet - still waiting on the first poll tick
      expect(push).not.toHaveBeenCalled();

      await vi.advanceTimersByTimeAsync(5000);

      expect(apiService.getStepStatus).toHaveBeenCalledWith(1, BATCH_ID);
      expect(push).toHaveBeenCalledWith({
        name: "ParticipationTypeConsentOverview",
        params: { experiment: 1 }
      });

      wrapper.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  // when the roster isn't due for a sync, the backend runs prepareParticipation synchronously
  // and reportStep's own response is already COMPLETED - no polling should happen at all.
  it("routes immediately without polling when reportStep already reports COMPLETED", async () => {
    experimentService.update.mockResolvedValue({ status: 200 });
    apiService.reportStep.mockResolvedValue({
      status: 200,
      data: { batchId: BATCH_ID, status: "COMPLETED" }
    });

    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
    await selectButtons[0].trigger("click");
    await flushPromisesAndTicks(wrapper);

    expect(push).toHaveBeenCalledWith({
      name: "ParticipationTypeConsentOverview",
      params: { experiment: 1 }
    });
    expect(apiService.getStepStatus).not.toHaveBeenCalled();
  });

  it("routes immediately without polling when reportStep already reports PROCESSED", async () => {
    experimentService.update.mockResolvedValue({ status: 200 });
    apiService.reportStep.mockResolvedValue({
      status: 200,
      data: { batchId: BATCH_ID, status: "PROCESSED" }
    });

    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
    await selectButtons[1].trigger("click");
    await flushPromisesAndTicks(wrapper);

    expect(push).toHaveBeenCalledWith({
      name: "ParticipationTypeManual",
      params: { experiment: 1 }
    });
    expect(apiService.getStepStatus).not.toHaveBeenCalled();
  });

  it("shows an error alert without polling when reportStep already reports FAILED", async () => {
    experimentService.update.mockResolvedValue({ status: 200 });
    apiService.reportStep.mockResolvedValue({
      status: 200,
      data: { batchId: BATCH_ID, status: "FAILED", message: "canvas error" }
    });

    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
    await selectButtons[0].trigger("click");
    await flushPromisesAndTicks(wrapper);

    expect(Swal.fire).toHaveBeenCalledWith(`An error occurred processing the enrollment. Error ID: ${BATCH_ID}`);
    expect(push).not.toHaveBeenCalled();
    expect(apiService.getStepStatus).not.toHaveBeenCalled();
  });

  it("selecting MANUAL routes to ParticipationTypeManual once the poll completes", async () => {
    vi.useFakeTimers();

    try {
      experimentService.update.mockResolvedValue({ status: 200 });
      apiService.reportStep.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });
      apiService.getStepStatus.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "COMPLETED" }
      });

      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment() }
      });

      const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
      await selectButtons[1].trigger("click");
      await flushWithFakeTimers(wrapper);
      await vi.advanceTimersByTimeAsync(5000);

      expect(push).toHaveBeenCalledWith({
        name: "ParticipationTypeManual",
        params: { experiment: 1 }
      });

      wrapper.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("selecting AUTO routes to ParticipationTypeAutoConfirm once the poll completes", async () => {
    vi.useFakeTimers();

    try {
      experimentService.update.mockResolvedValue({ status: 200 });
      apiService.reportStep.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });
      apiService.getStepStatus.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "PROCESSED" }
      });

      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment() }
      });

      const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
      await selectButtons[2].trigger("click");
      await flushWithFakeTimers(wrapper);
      await vi.advanceTimersByTimeAsync(5000);

      expect(push).toHaveBeenCalledWith({
        name: "ParticipationTypeAutoConfirm",
        params: { experiment: 1 }
      });

      wrapper.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("keeps polling every 5 seconds while the status is still IN_PROGRESS", async () => {
    vi.useFakeTimers();

    try {
      experimentService.update.mockResolvedValue({ status: 200 });
      apiService.reportStep.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });
      apiService.getStepStatus
        .mockResolvedValueOnce({ status: 200, data: { batchId: BATCH_ID, status: "IN_PROGRESS" } })
        .mockResolvedValueOnce({ status: 200, data: { batchId: BATCH_ID, status: "IN_PROGRESS" } })
        .mockResolvedValueOnce({ status: 200, data: { batchId: BATCH_ID, status: "COMPLETED" } });

      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment() }
      });

      const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
      await selectButtons[0].trigger("click");
      await flushWithFakeTimers(wrapper);

      await vi.advanceTimersByTimeAsync(5000);
      expect(push).not.toHaveBeenCalled();

      await vi.advanceTimersByTimeAsync(5000);
      expect(push).not.toHaveBeenCalled();

      await vi.advanceTimersByTimeAsync(5000);
      expect(apiService.getStepStatus).toHaveBeenCalledTimes(3);
      expect(push).toHaveBeenCalledWith({
        name: "ParticipationTypeConsentOverview",
        params: { experiment: 1 }
      });

      // polling must stop once a terminal status is reached - no further calls on later ticks
      await vi.advanceTimersByTimeAsync(5000);
      expect(apiService.getStepStatus).toHaveBeenCalledTimes(3);

      wrapper.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("shows an error alert and does not navigate when the poll reports a FAILED status", async () => {
    vi.useFakeTimers();

    try {
      experimentService.update.mockResolvedValue({ status: 200 });
      apiService.reportStep.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });
      apiService.getStepStatus.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "FAILED", message: "canvas error" }
      });

      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment() }
      });

      const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
      await selectButtons[0].trigger("click");
      await flushWithFakeTimers(wrapper);
      await vi.advanceTimersByTimeAsync(5000);

      expect(Swal.fire).toHaveBeenCalledWith(`An error occurred processing the enrollment. Error ID: ${BATCH_ID}`);
      expect(push).not.toHaveBeenCalled();

      // polling must stop after the FAILED status - no further calls on later ticks
      await vi.advanceTimersByTimeAsync(5000);
      expect(apiService.getStepStatus).toHaveBeenCalledTimes(1);

      wrapper.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("shows a generic error alert when the poll reports FAILED with no message", async () => {
    vi.useFakeTimers();

    try {
      experimentService.update.mockResolvedValue({ status: 200 });
      apiService.reportStep.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });
      apiService.getStepStatus.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "FAILED" }
      });

      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment() }
      });

      const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
      await selectButtons[0].trigger("click");
      await flushWithFakeTimers(wrapper);
      await vi.advanceTimersByTimeAsync(5000);

      expect(Swal.fire).toHaveBeenCalledWith(
        `An error occurred processing the enrollment. Error ID: ${BATCH_ID}`
      );
      expect(push).not.toHaveBeenCalled();

      wrapper.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("gives up and shows an error alert after polling for the default 2 hours with no terminal status", async () => {
    vi.useFakeTimers();

    try {
      experimentService.update.mockResolvedValue({ status: 200 });
      apiService.reportStep.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });
      apiService.getStepStatus.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });

      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment() }
      });

      const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
      await selectButtons[0].trigger("click");
      await flushWithFakeTimers(wrapper);

      // just under 2 hours of 5-second ticks: still polling, no alert yet
      await vi.advanceTimersByTimeAsync(119 * 60 * 1000);
      expect(Swal.fire).not.toHaveBeenCalled();
      expect(push).not.toHaveBeenCalled();

      // past the 2-hour mark: gives up
      await vi.advanceTimersByTimeAsync(2 * 60 * 1000);

      expect(Swal.fire).toHaveBeenCalledWith(
        "Preparing participants is taking longer than expected. Please try again later."
      );
      expect(push).not.toHaveBeenCalled();

      const callCountAtGiveUp = apiService.getStepStatus.mock.calls.length;

      // polling must actually stop after giving up - no further calls on later ticks
      await vi.advanceTimersByTimeAsync(5000);
      expect(apiService.getStepStatus).toHaveBeenCalledTimes(callCountAtGiveUp);

      wrapper.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("respects a configured participantStatusPollMaxHours instead of the 2-hour default", async () => {
    vi.useFakeTimers();

    try {
      const pinia = createPinia();
      setActivePinia(pinia);
      configurationModule().configurations = { participantStatusPollMaxHours: 1 };

      experimentService.update.mockResolvedValue({ status: 200 });
      apiService.reportStep.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });
      apiService.getStepStatus.mockResolvedValue({
        status: 200,
        data: { batchId: BATCH_ID, status: "IN_PROGRESS" }
      });

      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment() },
        pinia
      });

      const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
      await selectButtons[0].trigger("click");
      await flushWithFakeTimers(wrapper);

      // just under the configured 1 hour: still polling, no alert yet
      await vi.advanceTimersByTimeAsync(59 * 60 * 1000);
      expect(Swal.fire).not.toHaveBeenCalled();

      // past the configured 1-hour mark: gives up (rather than waiting for the 2-hour default)
      await vi.advanceTimersByTimeAsync(2 * 60 * 1000);
      expect(Swal.fire).toHaveBeenCalledWith(
        "Preparing participants is taking longer than expected. Please try again later."
      );

      wrapper.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("shows an error alert and does not navigate when the save fails", async () => {
    experimentService.update.mockResolvedValue({
      status: 400,
      message: "Something went wrong"
    });

    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
    await selectButtons[0].trigger("click");
    await flushPromisesAndTicks(wrapper);

    expect(Swal.fire).toHaveBeenCalledWith("Error: Something went wrong");
    expect(push).not.toHaveBeenCalled();
    expect(apiService.getStepStatus).not.toHaveBeenCalled();
  });

  it("shows an error alert and does not navigate when reportStep fails", async () => {
    experimentService.update.mockResolvedValue({ status: 200 });
    apiService.reportStep.mockResolvedValue({ status: 500, message: "boom" });

    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
    await selectButtons[0].trigger("click");
    await flushPromisesAndTicks(wrapper);

    expect(Swal.fire).toHaveBeenCalledWith("Error: boom");
    expect(push).not.toHaveBeenCalled();
    expect(apiService.getStepStatus).not.toHaveBeenCalled();
  });

  it("shows a generic error alert and does not navigate when reportStep resolves with no data (e.g. a network failure)", async () => {
    experimentService.update.mockResolvedValue({ status: 200 });
    apiService.reportStep.mockResolvedValue(null);

    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
    await selectButtons[0].trigger("click");
    await flushPromisesAndTicks(wrapper);

    expect(Swal.fire).toHaveBeenCalledWith(
      "There was an error preparing participants for this experiment."
    );
    expect(push).not.toHaveBeenCalled();
    expect(apiService.getStepStatus).not.toHaveBeenCalled();
  });

  it("shows a generic error alert and does not poll when reportStep succeeds but returns no batchId", async () => {
    experimentService.update.mockResolvedValue({ status: 200 });
    apiService.reportStep.mockResolvedValue({ status: 200, data: {} });

    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment() }
    });

    const selectButtons = wrapper.findAllComponents({ name: "VBtn" });
    await selectButtons[0].trigger("click");
    await flushPromisesAndTicks(wrapper);

    expect(Swal.fire).toHaveBeenCalledWith(
      "There was an error preparing participants for this experiment."
    );
    expect(push).not.toHaveBeenCalled();
    expect(apiService.getStepStatus).not.toHaveBeenCalled();
  });

  describe("once the experiment has started", () => {
    const consentPanelButton = wrapper => wrapper
      .findAllComponents({ name: "VExpansionPanel" })[0]
      .findComponent({ name: "VBtn" });

    it("grays out the Consent option for a manual or automatic experiment", async () => {
      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment({ participationType: "MANUAL", started: 1731859200000 }) }
      });

      await wrapper.vm.$nextTick();

      const panels = wrapper.findAllComponents({ name: "VExpansionPanel" });

      expect(panels[0].classes()).toContain("panel-locked");
      expect(consentPanelButton(wrapper).props("disabled")).toBe(true);
      const help = panels[0].findComponent({ name: "VTooltip" });
      expect(help.props("activator")).toBe("parent");
      expect(panels[0].attributes("tabindex")).toBe("0");
      expect(panels[2].findComponent({ name: "VTooltip" }).exists()).toBe(false);

      await help.setValue(true);
      await flushPromisesAndTicks(wrapper);

      expect(document.body.querySelector(".tool-tip-content .tool-tip-content-body").textContent)
        .toContain("are already participating in it, so they can no longer be asked to consent.");
      expect(panels[2].classes()).not.toContain("panel-locked");
      expect(panels[2].findComponent({ name: "VBtn" }).props("disabled")).toBe(false);
    });

    it("does not save a switch to Consent", async () => {
      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment({ participationType: "AUTO", started: 1731859200000 }) }
      });

      await wrapper.vm.$nextTick();
      await consentPanelButton(wrapper).trigger("click");

      expect(experimentService.update).not.toHaveBeenCalled();
    });

    it("leaves Consent available for an experiment that already uses it", async () => {
      const wrapper = mountComponent(SelectionMethod, {
        props: { experiment: buildExperiment({ participationType: "CONSENT", started: 1731859200000 }) }
      });

      await wrapper.vm.$nextTick();

      expect(wrapper.findAllComponents({ name: "VExpansionPanel" })[0].classes()).not.toContain("panel-locked");
      expect(consentPanelButton(wrapper).props("disabled")).toBe(false);
      expect(wrapper.findComponent({ name: "VTooltip" }).exists()).toBe(false);
    });
  });

  it("leaves Consent available before the experiment has started", async () => {
    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment({ participationType: "MANUAL", started: null }) }
    });

    await wrapper.vm.$nextTick();

    expect(wrapper.findComponent({ name: "VTooltip" }).exists()).toBe(false);
  });

  it("shows the consent-file-missing alert only in edit mode for a CONSENT experiment without a consent file", async () => {
    const wrapper = mountComponent(SelectionMethod, {
      props: {
        experiment: buildExperiment({
          participationType: "CONSENT",
          consent: null
        })
      }
    });

    const navigationStore = navigationModule();
    navigationStore.editMode = { callerPage: { name: "Home" } };

    await wrapper.vm.$nextTick();

    expect(wrapper.text()).toContain(
      "Please complete the participation section"
    );
  });

  it("saveExit navigates to the caller page from edit mode, defaulting to Home", () => {
    const wrapper = mountComponent(SelectionMethod, {
      props: { experiment: buildExperiment({ experimentId: 7 }) }
    });

    wrapper.vm.saveExit();

    expect(push).toHaveBeenCalledWith({
      name: "Home",
      params: { experiment: 7 }
    });
  });
});

async function flushPromisesAndTicks(wrapper) {
  await wrapper.vm.$nextTick();
  await new Promise(resolve => setTimeout(resolve));
  await wrapper.vm.$nextTick();
}

// flushPromisesAndTicks' bare setTimeout becomes a fake timer once vi.useFakeTimers() is
// active, and never resolves without an explicit advance - use this instead in those tests.
async function flushWithFakeTimers(wrapper) {
  await wrapper.vm.$nextTick();
  await vi.advanceTimersByTimeAsync(0);
  await wrapper.vm.$nextTick();
}
