variable "subscription_id" {
  type        = string
  description = "Target Azure Subscription ID for read-only UACRF S03 discovery."
}

variable "environment" {
  type        = string
  description = "Environment label."
  default     = "sandbox"
}
