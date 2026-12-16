# Dead-Letter Queue (DLQ) para mensagens inbound que falharem após maxReceiveCount
resource "aws_sqs_queue" "billing_os_events_dlq" {
  name       = "${var.sqs_inbound_queue_name}-dlq.fifo"
  fifo_queue = true

  message_retention_seconds = 1209600 # 14 dias

  tags = {
    Name = "${var.sqs_inbound_queue_name}-dlq.fifo"
  }
}

# Fila SQS FIFO de consumo de eventos da OS pelo Billing (ex.: DiagnosticoFinalizado)
resource "aws_sqs_queue" "billing_os_events" {
  name                        = "${var.sqs_inbound_queue_name}.fifo"
  fifo_queue                  = true
  content_based_deduplication = true
  visibility_timeout_seconds  = 60

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.billing_os_events_dlq.arn
    maxReceiveCount     = var.sqs_max_receive_count
  })

  tags = {
    Name = "${var.sqs_inbound_queue_name}.fifo"
  }
}

data "aws_iam_policy_document" "billing_os_events_queue_policy" {
  statement {
    sid     = "AllowOsEventsSnsTopicToSendMessage"
    effect  = "Allow"
    actions = ["sqs:SendMessage"]

    principals {
      type        = "Service"
      identifiers = ["sns.amazonaws.com"]
    }

    resources = [aws_sqs_queue.billing_os_events.arn]

    condition {
      test     = "ArnEquals"
      variable = "aws:SourceArn"
      values   = [data.aws_sns_topic.os_events.arn]
    }
  }
}

resource "aws_sqs_queue_policy" "billing_os_events" {
  queue_url = aws_sqs_queue.billing_os_events.id
  policy    = data.aws_iam_policy_document.billing_os_events_queue_policy.json
}

# Assinatura da fila do Billing no tópico SNS FIFO os-events.fifo com filter policy
resource "aws_sns_topic_subscription" "os_events_to_billing" {
  topic_arn            = data.aws_sns_topic.os_events.arn
  protocol             = "sqs"
  endpoint             = aws_sqs_queue.billing_os_events.arn
  raw_message_delivery = true
  filter_policy = jsonencode({
    eventType = var.sns_filter_event_types
  })

  depends_on = [aws_sqs_queue_policy.billing_os_events]
}
