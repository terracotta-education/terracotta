var status = {
  attachment: {
    created: "CREATED",
    deleted: "DELETED",
    error: "ERROR",
    uploaded: "UPLOADED"
  },
  message: {
    canceled: "CANCELED",
    copied: "COPIED",
    created: "CREATED",
    deleted: "DELETED",
    disabled: "DISABLED",
    edited: "EDITED",
    error: "ERROR",
    incomplete: "INCOMPLETE",
    processing: "PROCESSING",
    published: "PUBLISHED",
    queued: "QUEUED",
    ready: "READY",
    sent: "SENT",
    unpublished: "UNPUBLISHED"
  }
};

export const attachment = status.attachment;
export const message = status.message;

export const editableMessageStatuses = [
  message.copied,
  message.created,
  message.disabled,
  message.edited,
  message.incomplete,
  message.published,
  message.ready,
  message.unpublished
];
